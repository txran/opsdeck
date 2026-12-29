package com.tang.wcg.opsdeck.server.agent;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.CryptoUtil;
import com.tang.wcg.opsdeck.common.util.RedisUtil;
import com.tang.wcg.opsdeck.common.util.Sm3Util;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.server.manage.ServerRegisteredEvent;
import com.tang.wcg.opsdeck.server.manage.ServerService;
import com.tang.wcg.opsdeck.server.manage.ServerType;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Agent 接入（技术设计 7.2，ADR-005）。
 * <p>
 * Agent 常驻 HTTP 服务，平台主动调用；平台不再有心跳与任务队列。
 * 注册时平台先用一次性注册码验证身份，再回调 GET /healthz 确认端口可达，通了才落库。
 */
@Slf4j
@Service
public class AgentService {

    /** 注册码键：opsdeck:agent:register:{sm3(注册码)} */
    private static final String REGISTER_KEY_PREFIX = "opsdeck:agent:register:";
    private static final String TOKEN_SEPARATOR = ".";
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int DEFAULT_AGENT_PORT = 9781;

    /** 原子取出并删除注册码，保证一次性；值里带生成时的部门与环境 */
    private static final DefaultRedisScript<String> CONSUME_REGISTER_CODE = new DefaultRedisScript<>(
            "local v = redis.call('GET', KEYS[1]); if v then redis.call('DEL', KEYS[1]) end; return v",
            String.class);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern HOST_PATTERN = Pattern.compile("[A-Za-z0-9._:%\\-\\[\\]]{1,255}");

    private final ServerMapper serverMapper;
    private final RedisUtil redis;
    private final OpsdeckProperties properties;
    private final AgentHttpClient agentHttpClient;
    private final ApplicationEventPublisher eventPublisher;
    private final DataScopeService dataScopeService;

    public AgentService(ServerMapper serverMapper,
                        RedisUtil redis,
                        OpsdeckProperties properties,
                        AgentHttpClient agentHttpClient,
                        ApplicationEventPublisher eventPublisher,
                        DataScopeService dataScopeService) {
        this.serverMapper = serverMapper;
        this.redis = redis;
        this.properties = properties;
        this.agentHttpClient = agentHttpClient;
        this.eventPublisher = eventPublisher;
        this.dataScopeService = dataScopeService;
    }

    /** 生成一次性注册码，页面上给用户执行安装命令用。Redis 里只存 SM3 摘要。 */
    public String createRegisterCode() {
        DataScope scope = dataScopeService.current();
        String code = randomCode(12);
        redis.set(registerKey(code),
                scope.departmentId() + ":" + scope.environmentId(),
                Duration.ofHours(properties.getAgent().getRegisterCodeTtlHours()));
        return code;
    }

    /**
     * 注册：注册码一次性；先回调 /healthz 验证端口可达，通了才创建服务器记录并下发令牌。
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentRegisterResponse register(AgentRegisterRequest request, String remoteAddr) {
        String scopeValue = redis.execute(CONSUME_REGISTER_CODE,
                List.of(registerKey(request.code())));
        if (scopeValue == null || scopeValue.isBlank()) {
            throw new BizException(ServerErrorCode.REGISTER_CODE_INVALID);
        }
        String[] scopeParts = scopeValue.split(":");
        if (scopeParts.length != 2) {
            throw new BizException(ServerErrorCode.REGISTER_CODE_INVALID);
        }
        Long departmentId = Long.valueOf(scopeParts[0]);
        Long environmentId = Long.valueOf(scopeParts[1]);

        String agentId = UUID.randomUUID().toString();
        String token = agentId + TOKEN_SEPARATOR + randomToken();
        String hostIp = safeHost(hasText(request.hostIp()) ? request.hostIp().trim() : remoteAddr);
        int port = request.port() == null ? DEFAULT_AGENT_PORT : request.port();
        if (port < 1 || port > 65535) {
            throw BizException.paramError("Agent 监听端口必须在 1~65535 之间");
        }

        AgentHttpClient.Health health = agentHttpClient.healthz(hostIp, port, token);
        if (!health.ok()) {
            throw new BizException(ServerErrorCode.CONNECT_FAILED,
                    "Agent 端口不可达（" + hostIp + ":" + port
                            + "），请检查防火墙、安全组或 SELinux 是否放行该端口");
        }

        Server server = new Server();
        server.setDepartmentId(departmentId);
        server.setEnvironmentId(environmentId);
        server.setServerName(uniqueName(request));
        server.setHostIp(hostIp);
        server.setServerType(ServerType.APP);
        server.setServicePortStart(com.tang.wcg.opsdeck.server.manage.ServerPortPool.DEFAULT_START);
        server.setServicePortEnd(com.tang.wcg.opsdeck.server.manage.ServerPortPool.DEFAULT_END);
        server.setAccessType(AccessType.AGENT);
        server.setAccessPort(port);
        server.setAgentId(agentId);
        server.setAgentToken(CryptoUtil.encrypt(token));
        server.setAgentVersion(request.agentVersion());
        server.setOnlineStatus(OnlineStatus.ONLINE);
        server.setFailCount(0);
        server.setLastHeartbeatTime(LocalDateTime.now().withNano(0));
        server.setOsName(request.osName());
        server.setCpuArch(request.cpuArch());
        server.setCpuCores(request.cpuCores());
        // 实例安装目录默认用 Agent 运行用户的 ~/.opsdeck，无需手工填写
        String installRoot = ServerService.defaultInstallRoot(request.homeDir());
        if (installRoot != null) {
            server.setInstallRoot(installRoot);
        }
        serverMapper.insert(server);

        // 注册完成后自动扫一次 JDK（PRD FR-02）
        eventPublisher.publishEvent(new ServerRegisteredEvent(server.getId()));
        log.info("Agent 注册成功：serverId={} name={} ip={}:{} arch={}",
                server.getId(), server.getServerName(), hostIp, port, request.cpuArch());

        return new AgentRegisterResponse(agentId, token);
    }

    /** 启动 / IP 变化时上报当前地址；用令牌鉴权，不轮询 */
    public void announce(String token, AgentAnnounceRequest request) {
        Server server = authenticate(token);
        Server update = new Server();
        update.setId(server.getId());
        if (hasText(request.hostIp())) {
            update.setHostIp(safeHost(request.hostIp().trim()));
        }
        if (request.port() != null && request.port() >= 1 && request.port() <= 65535) {
            update.setAccessPort(request.port());
        }
        serverMapper.updateById(update);
        log.info("Agent 上报地址：serverId={} {}:{}", server.getId(),
                update.getHostIp() == null ? server.getHostIp() : update.getHostIp(),
                update.getAccessPort() == null ? server.getAccessPort() : update.getAccessPort());
    }

    /**
     * 重置令牌。必须先用旧令牌调 Agent 的 POST /token 落盘成功，再改库；
     * 反过来会出现「库里有新令牌、Agent 还认旧令牌」→ 之后全部 401。
     */
    public void resetToken(Long serverId) {
        Server server = serverMapper.selectById(serverId);
        if (server == null) {
            throw new BizException(ServerErrorCode.SERVER_NOT_FOUND);
        }
        if (server.getAccessType() != AccessType.AGENT) {
            throw new BizException(ServerErrorCode.NOT_AGENT_SERVER);
        }
        String agentId = hasText(server.getAgentId()) ? server.getAgentId() : UUID.randomUUID().toString();
        String oldToken = agentHttpClient.tokenOf(server);
        String newToken = agentId + TOKEN_SEPARATOR + randomToken();
        try {
            agentHttpClient.resetToken(server, oldToken, newToken);
        } catch (Exception e) {
            log.warn("重置 Agent 令牌失败 serverId={}：{}", serverId, e.getMessage());
            throw new BizException(ServerErrorCode.CONNECT_FAILED,
                    "无法让 Agent 落盘新令牌：" + e.getMessage()
                            + "。请确认 Agent 在线；也可上机修改 agent.state 后重启");
        }
        Server update = new Server();
        update.setId(serverId);
        update.setAgentId(agentId);
        update.setAgentToken(CryptoUtil.encrypt(newToken));
        serverMapper.updateById(update);
        log.info("Agent 令牌已重置 serverId={}", serverId);
    }

    /** 校验令牌并返回服务器。令牌格式 agentId.secret。 */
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
        String stored = CryptoUtil.decrypt(server.getAgentToken());
        if (stored == null || !constantTimeEquals(stored, token)) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        return server;
    }

    // ---------------- 内部方法 ----------------

    /** 服务器名称唯一：冲突时追加随机后缀 */
    private String uniqueName(AgentRegisterRequest request) {
        String base = hasText(request.hostname()) ? request.hostname().trim() : request.hostIp();
        if (!hasText(base)) {
            base = "agent";
        }
        if (base.length() > 48) {
            base = base.substring(0, 48);
        }
        Long exists = serverMapper.selectCount(Wrappers.<Server>lambdaQuery().eq(Server::getServerName, base));
        return exists == null || exists == 0 ? base : base + "-" + randomCode(6);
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

    /** hostIp 会拼进 http://{host}:{port}，不能让 / @ ? 等字符改变 URL 目标。 */
    private static String safeHost(String host) {
        if (host == null || !HOST_PATTERN.matcher(host).matches()) {
            throw BizException.paramError("hostIp 格式不正确，只能包含 IP 或主机名字符");
        }
        return host;
    }
}
