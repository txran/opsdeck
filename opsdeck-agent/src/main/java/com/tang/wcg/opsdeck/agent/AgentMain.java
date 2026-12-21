package com.tang.wcg.opsdeck.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * Agent 入口（技术设计 7.2、7.5、7.12）。
 * <p>
 * 流程：未注册则用注册码注册一次 → announce 当前地址 → 启动常驻 HTTP 服务。
 * 之后平台按需调用 /healthz、/metrics、/exec、/files；Agent 不再轮询。
 * IP 变化时由本机检测并重新 announce，不是轮询平台。
 * <p>
 * 服务进程由 start.sh 以 nohup 拉起，脱离 Agent，所以 Agent 重启不会影响业务。
 */
public final class AgentMain {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AgentConfig config;
    private final AgentState state;
    private final PlatformClient client;

    private volatile boolean running = true;
    private volatile String announcedIp;
    private AgentHttpServer server;
    private final CountDownLatch stopped = new CountDownLatch(1);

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
            Log.info("OpsDeck Agent " + HostInfo.VERSION + " 启动，" + HostInfo.describe());
            Log.info("平台地址：" + config.server() + "，监听端口：" + config.port()
                    + "，工作目录：" + config.workDir());
            agent.start();
        } catch (Exception e) {
            Log.error("Agent 启动失败", e);
            System.exit(1);
        }
    }

    private void start() throws Exception {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running = false;
            if (server != null) {
                server.stop();
            }
            stopped.countDown();
            Log.info("Agent 已停止");
        }, "opsdeck-agent-shutdown"));

        // 必须先起 HTTP 服务：平台在注册请求的处理过程中会同步回调 GET /healthz 验证端口可达。
        // 此时 Agent 尚未拿到令牌，/healthz 在「令牌为空」的窗口内放行；其余路由仍要求令牌。
        server = new AgentHttpServer(config, state);
        server.start();

        if (!state.registered()) {
            register();
        }
        announce();
        startIpWatcher();

        stopped.await();
    }

    /** 注册：注册码一次性，失败重试有限次；注册码无效时直接退出，等运维重新生成 */
    private void register() throws Exception {
        if (config.code() == null || config.code().isBlank()) {
            Log.error("缺少注册码（opsdeck.agent.code），无法注册");
            System.exit(1);
        }
        for (int attempt = 1; attempt <= 10 && running; attempt++) {
            try {
                ObjectNode body = JSON.createObjectNode();
                body.put("code", config.code());
                body.setAll(HostInfo.collect());
                body.put("port", config.port());
                JsonNode data = client.register(body);
                state.update(data.path("agentId").asText(), data.path("token").asText());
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

    private void announce() {
        String ip = HostInfo.localIp();
        try {
            client.announce(state.token(), ip, config.port());
            announcedIp = ip;
            Log.info("已上报当前地址：" + ip + ":" + config.port());
        } catch (Exception e) {
            Log.warn("上报地址失败：" + e.getMessage());
        }
    }

    /** IP 变化检查：只在变化时上报一次，不是轮询 */
    private void startIpWatcher() {
        Thread watcher = new Thread(() -> {
            while (running) {
                sleepSeconds(60);
                if (!running) {
                    return;
                }
                String ip = HostInfo.localIp();
                if (announcedIp == null || !announcedIp.equals(ip)) {
                    announce();
                }
            }
        }, "opsdeck-agent-ip-watcher");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void sleepSeconds(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
