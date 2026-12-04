package com.tang.wcg.omp.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Agent 入口（技术设计 7.2、7.5）。
 * <p>
 * 两个线程：
 * <ul>
 *   <li>心跳线程：按平台给的时间间隔上报指标与被监控进程的存活结果，同时取回下一轮要监控的进程清单；</li>
 *   <li>主线程：长轮询领任务，执行后回传结果。</li>
 * </ul>
 * 服务进程由 start.sh 以 nohup 拉起，脱离 Agent，所以 Agent 重启不会影响业务。
 */
public final class AgentMain {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AgentConfig config;
    private final AgentState state;
    private final PlatformClient client;

    /** 平台下发的待监控进程：instanceId + installDir */
    private volatile List<MonitorTarget> monitorTargets = List.of();
    private volatile boolean running = true;

    private AgentMain(AgentConfig config, AgentState state) {
        this.config = config;
        this.state = state;
        this.client = new PlatformClient(config.server());
    }

    public static void main(String[] args) {
        Path configPath = Path.of("agent.properties");
        for (int i = 0; i < args.length; i++) {
            if ("--config".equals(args[i]) && i + 1 < args.length) {
                configPath = Path.of(args[i + 1]);
            }
        }
        try {
            AgentConfig config = AgentConfig.load(configPath);
            AgentState state = AgentState.load(config.stateFile());
            AgentMain agent = new AgentMain(config, state);
            Log.info("OMP Agent " + HostInfo.VERSION + " 启动，" + HostInfo.describe());
            Log.info("平台地址：" + config.server() + "，工作目录：" + config.workDir());
            agent.start();
        } catch (Exception e) {
            Log.error("Agent 启动失败", e);
            System.exit(1);
        }
    }

    private void start() throws Exception {
        if (!state.registered()) {
            register();
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running = false;
            Log.info("Agent 正在停止");
        }));

        Thread heartbeat = new Thread(this::heartbeatLoop, "omp-agent-heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();

        pollLoop();
    }

    /** 注册：注册码一次性，失败重试有限次；注册码无效时直接退出，等运维重新生成 */
    private void register() throws Exception {
        if (config.code() == null || config.code().isBlank()) {
            Log.error("缺少注册码（omp.agent.code），无法注册");
            System.exit(1);
        }
        for (int attempt = 1; attempt <= 10 && running; attempt++) {
            try {
                JsonNode data = client.register(config.code(), HostInfo.collect());
                state.update(data.path("agentId").asText(), data.path("token").asText(),
                        data.path("heartbeatIntervalSec").asInt(60), data.path("pollHangSec").asInt(25));
                state.save(config.stateFile());
                Log.info("注册成功，agentId=" + state.agentId());
                return;
            } catch (PlatformClient.PlatformException e) {
                if (e.code() == 20011) {
                    Log.error("注册码无效或已使用：" + e.getMessage() + "。请在平台重新生成注册码后重装");
                    System.exit(1);
                }
                Log.warn("注册失败（第 " + attempt + " 次）：" + e.getMessage());
            } catch (Exception e) {
                Log.warn("注册失败（第 " + attempt + " 次）：" + e);
            }
            Thread.sleep(10_000);
        }
        System.exit(1);
    }

    // ---------------- 心跳 ----------------

    private void heartbeatLoop() {
        while (running) {
            int interval = Math.max(10, state.heartbeatIntervalSec());
            try {
                sendHeartbeat();
            } catch (PlatformClient.PlatformException e) {
                Log.warn("心跳被拒绝：" + e.getMessage());
            } catch (Exception e) {
                Log.warn("心跳失败：" + e);
            }
            sleepSeconds(interval);
        }
    }

    private void sendHeartbeat() throws Exception {
        ObjectNode body = JSON.createObjectNode();
        body.set("metrics", MetricsCollector.collect());
        body.put("agentVersion", HostInfo.VERSION);

        ArrayNode reports = body.putArray("procReports");
        for (MonitorTarget target : monitorTargets) {
            ObjectNode report = reports.addObject();
            report.put("instanceId", target.instanceId);
            Integer pid = ProcessManager.readPid(target.installDir);
            report.put("alive", ProcessManager.isRunning(target.installDir));
            if (pid != null) {
                report.put("pid", pid);
            }
        }

        JsonNode response = client.heartbeat(state.token(), body);
        if (response == null) {
            return;
        }
        int interval = response.path("heartbeatIntervalSec").asInt(state.heartbeatIntervalSec());
        int hang = response.path("pollHangSec").asInt(state.pollHangSec());
        state.update(state.agentId(), state.token(), interval, hang);

        List<MonitorTarget> targets = new ArrayList<>();
        for (JsonNode node : response.path("monitorProcs")) {
            targets.add(new MonitorTarget(node.path("instanceId").asLong(), node.path("installDir").asText()));
        }
        monitorTargets = targets;
    }

    // ---------------- 任务 ----------------

    private void pollLoop() {
        TaskRunner runner = new TaskRunner(client, state.token());
        while (running) {
            try {
                JsonNode task = client.poll(state.token(), state.pollHangSec());
                if (task == null) {
                    continue;
                }
                long taskId = task.path("taskId").asLong();
                String type = task.path("type").asText();
                JsonNode payload = parsePayload(task.path("payload").asText(null));
                Log.info("收到任务 " + taskId + "：" + type);
                try {
                    String result = runner.execute(type, payload);
                    client.submitResult(state.token(), taskId, "SUCCESS", result, null);
                    Log.info("任务 " + taskId + " 执行完成");
                } catch (Exception e) {
                    Log.warn("任务 " + taskId + " 执行失败：" + e.getMessage());
                    client.submitResult(state.token(), taskId, "FAIL", null, e.getMessage());
                }
            } catch (PlatformClient.PlatformException e) {
                Log.warn("领取任务被拒绝：" + e.getMessage());
                sleepSeconds(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                Log.warn("领取任务失败：" + e);
                sleepSeconds(5);
            }
        }
    }

    private static JsonNode parsePayload(String text) throws Exception {
        if (text == null || text.isBlank()) {
            return JSON.createObjectNode();
        }
        return JSON.readTree(text);
    }

    private static void sleepSeconds(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 平台要求监控的进程 */
    private record MonitorTarget(long instanceId, String installDir) {
    }
}
