package com.tang.wcg.omp.server.agent;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.util.CryptoUtil;
import com.tang.wcg.omp.common.util.Sm3Util;
import com.tang.wcg.omp.server.manage.AccessType;
import com.tang.wcg.omp.server.manage.OnlineStatus;
import com.tang.wcg.omp.server.manage.Server;
import com.tang.wcg.omp.server.manage.ServerErrorCode;
import com.tang.wcg.omp.server.manage.ServerMapper;
import com.tang.wcg.omp.server.metric.MetricService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Agent 接入（技术设计 7.2）。
 * <p>
 * 平台不主动连 Agent：Agent 注册、心跳、长轮询领任务，平台把要执行的动作用任务表下发，
 * 再由 {@link com.tang.wcg.omp.server.channel.AgentChannel} 等结果。这样 Agent 侧不需要开放端口。
 */
@Slf4j
@Service
public class AgentService {

    /** 注册码键：omp:agent:register:{code} */
    private static final String REGISTER_KEY_PREFIX = "omp:agent:register:";
    /** 心跳键：omp:agent:hb:{agentId} */
    private static final String HEARTBEAT_KEY_PREFIX = "omp:agent:hb:";
    private static final String TOKEN_SEPARATOR = ".";
    /** 令牌摘要前缀：新数据只存 SM3 摘要，不存可还原的密文 */
    private static final String TOKEN_DIGEST_PREFIX = "sm3:";
    private static final int POLL_INTERVAL_MS = 400;
    private static final int WAIT_INTERVAL_MS = 250;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    /** 校验并删除注册码，保证一次性（键存在且值为 1 时删除） */
    private static final DefaultRedisScript<Long> VERIFY_AND_DELETE = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ServerMapper serverMapper;
    private final AgentTaskMapper taskMapper;
    private final StringRedisTemplate redis;
    private final OmpProperties properties;
    private final MetricService metricService;
    private final ObjectMapper objectMapper;
    /**
     * 用 ObjectProvider 延迟取实现：服务模块的监控钩子依赖实例服务，实例服务又依赖通道工厂，
     * 直接注入 List 会形成构造期循环依赖。
     */
    private final ObjectProvider<ProcessMonitorHook> monitorHooks;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    public AgentService(ServerMapper serverMapper,
                        AgentTaskMapper taskMapper,
                        StringRedisTemplate redis,
                        OmpProperties properties,
                        MetricService metricService,
                        ObjectMapper objectMapper,
                        ObjectProvider<ProcessMonitorHook> monitorHooks,
                        org.springframework.context.ApplicationEventPublisher eventPublisher) {
        this.serverMapper = serverMapper;
        this.taskMapper = taskMapper;
        this.redis = redis;
        this.properties = properties;
        this.metricService = metricService;
        this.objectMapper = objectMapper;
        this.monitorHooks = monitorHooks;
        this.eventPublisher = eventPublisher;
    }

    // ---------------- 注册码与令牌 ----------------

    /** 生成一次性注册码，页面上给用户执行安装命令用。Redis 里只存 SM3 摘要，泄库也拿不到可用注册码。 */
    public String createRegisterCode() {
        String code = randomCode(12);
        redis.opsForValue().set(registerKey(code), "1",
                properties.getAgent().getRegisterCodeTtlHours(), TimeUnit.HOURS);
        return code;
    }

    /** 重置令牌：旧令牌立即失效，新令牌只在这里返回一次。 */
    public String resetToken(Long serverId) {
        Server server = serverMapper.selectById(serverId);
        if (server == null) {
            throw new BizException(ServerErrorCode.SERVER_NOT_FOUND);
        }
        if (server.getAccessType() != AccessType.AGENT) {
            throw new BizException(ServerErrorCode.NOT_AGENT_SERVER);
        }
        String agentId = server.getAgentId() == null ? UUID.randomUUID().toString() : server.getAgentId();
        String token = agentId + TOKEN_SEPARATOR + randomToken();
        Server update = new Server();
        update.setId(serverId);
        update.setAgentId(agentId);
        update.setAgentToken(tokenDigest(token));
        serverMapper.updateById(update);
        return token;
    }

    // ---------------- Agent 调用的四个接口 ----------------

    /** 注册：校验一次性注册码，创建服务器记录并返回令牌。 */
    public AgentRegisterResponse register(AgentRegisterRequest request) {
        Long consumed = redis.execute(VERIFY_AND_DELETE,
                List.of(registerKey(request.code())), "1");
        if (consumed == null || consumed == 0) {
            throw new BizException(ServerErrorCode.REGISTER_CODE_INVALID);
        }

        String agentId = UUID.randomUUID().toString();
        String token = agentId + TOKEN_SEPARATOR + randomToken();

        Server server = new Server();
        server.setServerName(uniqueName(request));
        server.setHostIp(hasText(request.hostIp()) ? request.hostIp() : "0.0.0.0");
        server.setAccessType(AccessType.AGENT);
        server.setSshPort(22);
        server.setAgentId(agentId);
        server.setAgentToken(tokenDigest(token));
        server.setAgentVersion(request.agentVersion());
        server.setOnlineStatus(OnlineStatus.ONLINE);
        server.setFailCount(0);
        server.setLastHeartbeatTime(LocalDateTime.now().withNano(0));
        server.setOsName(request.osName());
        server.setCpuArch(request.cpuArch());
        server.setCpuCores(request.cpuCores());
        server.setMemTotalMb(request.memTotalMb());
        server.setDiskTotalMb(request.diskTotalMb());
        // 实例安装目录由用户在服务器配置里补填，未填前该服务器不能部署（EX-22）
        serverMapper.insert(server);

        // 注册完成后自动扫一次 JDK（PRD FR-02）
        eventPublisher.publishEvent(new com.tang.wcg.omp.server.manage.ServerRegisteredEvent(server.getId()));

        redis.opsForValue().set(HEARTBEAT_KEY_PREFIX + agentId, "1",
                properties.getAgent().getLostAfterSec(), TimeUnit.SECONDS);
        log.info("Agent 注册成功：serverId={} name={} ip={} arch={}",
                server.getId(), server.getServerName(), server.getHostIp(), request.cpuArch());

        return new AgentRegisterResponse(agentId, token,
                properties.getAgent().getHeartbeatIntervalSec(), properties.getAgent().getPollHangSec());
    }

    /** 心跳：刷新在线状态、写指标、应用进程存活结果，并下发待监控进程清单。 */
    public AgentHeartbeatResponse heartbeat(String token, AgentHeartbeatRequest request) {
        Server server = authenticate(token);
        LocalDateTime now = LocalDateTime.now().withNano(0);

        Server update = new Server();
        update.setId(server.getId());
        update.setOnlineStatus(OnlineStatus.ONLINE);
        update.setFailCount(0);
        update.setLastHeartbeatTime(now);
        if (hasText(request.agentVersion())) {
            update.setAgentVersion(request.agentVersion());
        }
        serverMapper.updateById(update);

        redis.opsForValue().set(HEARTBEAT_KEY_PREFIX + server.getAgentId(), "1",
                properties.getAgent().getLostAfterSec(), TimeUnit.SECONDS);

        if (request.metrics() != null) {
            try {
                metricService.record(server.getId(), request.metrics());
            } catch (Exception e) {
                log.warn("写入 Agent 上报的指标失败 serverId={}", server.getId(), e);
            }
        }
        if (request.procReports() != null && !request.procReports().isEmpty()) {
            for (ProcessMonitorHook hook : hooks()) {
                try {
                    hook.applyProcReports(server.getId(), request.procReports());
                } catch (Exception e) {
                    log.warn("应用进程存活结果失败 serverId={}：{}", server.getId(), e.getMessage());
                }
            }
        }

        return new AgentHeartbeatResponse(monitorTargets(server.getId()),
                properties.getAgent().getHeartbeatIntervalSec(), properties.getAgent().getPollHangSec());
    }

    /**
     * 长轮询领任务：最多挂起 pollHangSec，没有任务返回 null。
     * 每个 Agent 最多占用一个请求线程，100 台服务器规模下线程数可控（tomcat.threads.max 已调大）。
     */
    public AgentTaskView poll(String token) {
        Server server = authenticate(token);
        long deadline = System.currentTimeMillis() + properties.getAgent().getPollHangSec() * 1000L;
        while (true) {
            AgentTaskView view = claimNext(server.getId());
            if (view != null) {
                return view;
            }
            if (System.currentTimeMillis() >= deadline) {
                return null;
            }
            sleep(POLL_INTERVAL_MS);
        }
    }

    /** 回传任务结果。任务必须属于该 Agent，防止越权改别人的任务。 */
    public void submitResult(String token, Long taskId, AgentTaskResultRequest request) {
        Server server = authenticate(token);
        AgentTask task = taskMapper.selectById(taskId);
        if (task == null || !server.getId().equals(task.getServerId())) {
            throw BizException.paramError("任务不存在或不属于当前服务器");
        }
        boolean ok = "SUCCESS".equalsIgnoreCase(request.status());
        AgentTask update = new AgentTask();
        update.setId(taskId);
        update.setTaskStatus(ok ? AgentTask.AgentTaskStatus.SUCCESS : AgentTask.AgentTaskStatus.FAIL);
        update.setResultText(request.result() != null ? request.result() : request.errorMsg());
        update.setFinishTime(LocalDateTime.now().withNano(0));
        taskMapper.updateById(update);
    }

    // ---------------- 平台侧下发任务 ----------------

    /**
     * 下发任务并等待结果。Agent 未在约定时间内回传时抛 20013，由调用方决定是否降级。
     *
     * @param type       任务类型，必须是 Agent 白名单内的
     * @param payload    任务参数，序列化为 JSON
     * @param timeoutSec 等待秒数
     */
    public AgentTaskResult execute(Long serverId, AgentTask.AgentTaskType type, Object payload, int timeoutSec) {
        String json;
        try {
            json = payload == null ? null : objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            throw BizException.paramError("任务参数无法序列化：" + e.getMessage());
        }

        AgentTask task = new AgentTask();
        task.setServerId(serverId);
        task.setTaskType(type);
        task.setPayloadJson(json);
        task.setTaskStatus(AgentTask.AgentTaskStatus.PENDING);
        task.setRetryCount(0);
        // 过期时间比等待时间多留 30 秒，避免任务刚下发就作废
        task.setExpireTime(LocalDateTime.now().plusSeconds(timeoutSec + 30L));
        taskMapper.insert(task);

        long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
        while (System.currentTimeMillis() < deadline) {
            AgentTask current = taskMapper.selectById(task.getId());
            if (current == null) {
                break;
            }
            if (current.getTaskStatus() == AgentTask.AgentTaskStatus.SUCCESS
                    || current.getTaskStatus() == AgentTask.AgentTaskStatus.FAIL
                    || current.getTaskStatus() == AgentTask.AgentTaskStatus.EXPIRED) {
                return AgentTaskResult.of(current);
            }
            sleep(WAIT_INTERVAL_MS);
        }
        throw new BizException(ServerErrorCode.AGENT_TASK_TIMEOUT);
    }

    /** 校验令牌并返回服务器。令牌格式 agentId.secret，agentId 可走唯一索引定位。 */
    public Server authenticate(String token) {
        if (!hasText(token)) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        int dot = token.indexOf(TOKEN_SEPARATOR);
        if (dot <= 0 || dot == token.length() - 1) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        String agentId = token.substring(0, dot);
        Server server = serverMapper.selectOne(Wrappers.<Server>lambdaQuery().eq(Server::getAgentId, agentId));
        if (server == null || server.getAccessType() != AccessType.AGENT) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        String stored = server.getAgentToken();
        if (!tokenMatches(server, stored, token)) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        return server;
    }

    /**
     * 令牌校验。新数据存 SM3 摘要（不可逆，库泄露也拿不到可用令牌），
     * 改造前加密存储的旧令牌仍按密文比对，比对通过后顺手升级成摘要。
     */
    private boolean tokenMatches(Server server, String stored, String token) {
        if (stored == null || stored.isEmpty()) {
            return false;
        }
        if (stored.startsWith(TOKEN_DIGEST_PREFIX)) {
            return Sm3Util.hexEquals(stored.substring(TOKEN_DIGEST_PREFIX.length()), Sm3Util.digestHex(token));
        }
        String legacy = CryptoUtil.decrypt(stored);
        if (legacy == null || !constantTimeEquals(legacy, token)) {
            return false;
        }
        Server upgrade = new Server();
        upgrade.setId(server.getId());
        upgrade.setAgentToken(tokenDigest(token));
        serverMapper.updateById(upgrade);
        return true;
    }

    /** 令牌摘要：sm3: + 64 位十六进制。带前缀是为了和旧的密文格式区分。 */
    private static String tokenDigest(String token) {
        return TOKEN_DIGEST_PREFIX + Sm3Util.digestHex(token);
    }

    // ---------------- 内部方法 ----------------

    /** 抢占一条待领取任务：先查后乐观更新，多线程（重试与心跳并发）时不会重复下发 */
    private AgentTaskView claimNext(Long serverId) {
        LocalDateTime now = LocalDateTime.now();
        List<AgentTask> candidates = taskMapper.selectList(Wrappers.<AgentTask>lambdaQuery()
                .eq(AgentTask::getServerId, serverId)
                .eq(AgentTask::getTaskStatus, AgentTask.AgentTaskStatus.PENDING)
                .orderByAsc(AgentTask::getId)
                .last("LIMIT 5"));
        for (AgentTask candidate : candidates) {
            if (candidate.getExpireTime() != null && candidate.getExpireTime().isBefore(now)) {
                AgentTask expired = new AgentTask();
                expired.setId(candidate.getId());
                expired.setTaskStatus(AgentTask.AgentTaskStatus.EXPIRED);
                expired.setFinishTime(now.withNano(0));
                taskMapper.updateById(expired);
                continue;
            }
            AgentTask update = new AgentTask();
            update.setTaskStatus(AgentTask.AgentTaskStatus.DISPATCHED);
            int affected = taskMapper.update(update, Wrappers.<AgentTask>lambdaUpdate()
                    .eq(AgentTask::getId, candidate.getId())
                    .eq(AgentTask::getTaskStatus, AgentTask.AgentTaskStatus.PENDING));
            if (affected == 1) {
                return new AgentTaskView(candidate.getId(), candidate.getTaskType().name(), candidate.getPayloadJson());
            }
        }
        return null;
    }

    /**
     * 回收租约过期的任务。
     * <p>
     * 任务被领走时状态置为 DISPATCHED，如果 Agent 在这期间重启、断网，或者响应在网络上丢了，
     * 这条任务就再也没人管，调用方只能干等到超时。这里按 update_time 判断租约：
     * 超过 taskLeaseSec 仍未回传的退回 PENDING 重投，重投次数用尽则置为 EXPIRED，避免无限重试。
     * 白名单任务都是可重复执行的（建目录、查端口、查进程），重投不会带来副作用。
     * <p>
     * 独立成定时任务而不是放在领任务的循环里：轮询请求很密集，逐次扫库会给数据库带来无谓压力。
     */
    @Scheduled(initialDelay = 60_000, fixedDelay = 30_000)
    public void requeueExpiredTasks() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseDeadline = now.minusSeconds(Math.max(30, properties.getAgent().getTaskLeaseSec()));
        int maxRetry = Math.max(0, properties.getAgent().getTaskMaxRetry());
        int requeued = taskMapper.update(null, Wrappers.<AgentTask>lambdaUpdate()
                .set(AgentTask::getTaskStatus, AgentTask.AgentTaskStatus.PENDING)
                .setSql("retry_count = retry_count + 1")
                .eq(AgentTask::getTaskStatus, AgentTask.AgentTaskStatus.DISPATCHED)
                .lt(AgentTask::getUpdateTime, leaseDeadline)
                .lt(AgentTask::getRetryCount, maxRetry));
        if (requeued > 0) {
            log.warn("重投租约过期的 Agent 任务 {} 条", requeued);
        }
        taskMapper.update(null, Wrappers.<AgentTask>lambdaUpdate()
                .set(AgentTask::getTaskStatus, AgentTask.AgentTaskStatus.EXPIRED)
                .set(AgentTask::getFinishTime, now.withNano(0))
                .eq(AgentTask::getTaskStatus, AgentTask.AgentTaskStatus.DISPATCHED)
                .lt(AgentTask::getUpdateTime, leaseDeadline)
                .ge(AgentTask::getRetryCount, maxRetry));
    }

    private List<MonitorProc> monitorTargets(Long serverId) {
        for (ProcessMonitorHook hook : hooks()) {
            try {
                return hook.monitorTargets(serverId);
            } catch (Exception e) {
                log.warn("获取待监控进程失败 serverId={}：{}", serverId, e.getMessage());
            }
        }
        return List.of();
    }

    /** 取得所有已注册的监控钩子；没有实现时返回空列表 */
    private List<ProcessMonitorHook> hooks() {
        return monitorHooks.orderedStream().toList();
    }

    /** 服务器名称唯一：冲突时追加 agentId 前 6 位 */
    private String uniqueName(AgentRegisterRequest request) {
        String base = hasText(request.hostname()) ? request.hostname().trim() : request.hostIp();
        if (!hasText(base)) {
            base = "agent";
        }
        if (base.length() > 48) {
            base = base.substring(0, 48);
        }
        Long exists = serverMapper.selectCount(Wrappers.<Server>lambdaQuery().eq(Server::getServerName, base));
        if (exists == null || exists == 0) {
            return base;
        }
        return base + "-" + randomCode(6);
    }

    private static String randomCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private static String randomToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 注册码在 Redis 中的键：只存摘要，不存可用的注册码本身。 */
    private static String registerKey(String code) {
        return REGISTER_KEY_PREFIX + Sm3Util.digestHex(code);
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(ServerErrorCode.AGENT_TASK_TIMEOUT);
        }
    }

    /** 任务结果。ok=false 时 failReason 说明原因。 */
    public record AgentTaskResult(boolean ok, Integer exitStatus, String stdout, String stderr, String failReason) {

        static AgentTaskResult of(AgentTask task) {
            if (task.getTaskStatus() == AgentTask.AgentTaskStatus.SUCCESS) {
                return parse(task.getResultText());
            }
            if (task.getTaskStatus() == AgentTask.AgentTaskStatus.EXPIRED) {
                return new AgentTaskResult(false, null, "", "", "任务已过期，Agent 未领取");
            }
            return new AgentTaskResult(false, null, "", "", task.getResultText() == null ? "执行失败" : task.getResultText());
        }

        /** 结果约定为 JSON；解析不出来时整段当输出，不丢信息 */
        private static AgentTaskResult parse(String text) {
            if (text == null || text.isBlank()) {
                return new AgentTaskResult(true, 0, "", "", null);
            }
            try {
                Map<String, Object> map = new ObjectMapper().readValue(text, new TypeReference<>() {
                });
                Integer exit = map.get("exitStatus") instanceof Number n ? n.intValue() : 0;
                String out = Optional.ofNullable(map.get("stdout")).map(String::valueOf).orElse("");
                String err = Optional.ofNullable(map.get("stderr")).map(String::valueOf).orElse("");
                return new AgentTaskResult(exit == 0, exit, out, err, null);
            } catch (Exception e) {
                return new AgentTaskResult(true, 0, text, "", null);
            }
        }
    }
}
