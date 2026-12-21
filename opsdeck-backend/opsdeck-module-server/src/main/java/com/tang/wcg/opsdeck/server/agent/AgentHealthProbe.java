package com.tang.wcg.opsdeck.server.agent;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.concurrent.RoundGate;
import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.server.channel.HostMeta;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.system.config.SysConfigKeys;
import com.tang.wcg.opsdeck.system.config.SysConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 服务器探活（技术设计 7.2、7.7）。SSH 与 Agent 共用一套判定：
 * 平台主动探测，连续 3 次失败按「曾在线 → LOST，从未在线 → OFFLINE」处理。
 * <p>
 * 探测间隔来自 opsdeck_sys_config（server.probe.interval.sec）；这里用固定 10 秒 tick，
 * 累计到配置间隔才跑一轮，避免把配置表变成热表。
 */
@Slf4j
@Component
public class AgentHealthProbe {

    /** 连续失败达到该次数判定失联/离线 */
    private static final int FAIL_THRESHOLD = 3;
    private static final long TICK_MS = 10_000;

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final AgentHttpClient agentHttpClient;
    private final SysConfigService sysConfigService;
    private final ThreadPoolTaskExecutor executor;
    private final ScheduledTaskLock taskLock;

    private final RoundGate gate = new RoundGate();
    private volatile long lastRunAt;

    public AgentHealthProbe(ServerMapper serverMapper,
                            RemoteChannelFactory channelFactory,
                            AgentHttpClient agentHttpClient,
                            SysConfigService sysConfigService,
                            @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor,
                            ScheduledTaskLock taskLock) {
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.agentHttpClient = agentHttpClient;
        this.sysConfigService = sysConfigService;
        this.executor = executor;
        this.taskLock = taskLock;
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = TICK_MS)
    public void tick() {
        int interval = Math.max(10, sysConfigService.getInt(SysConfigKeys.SERVER_PROBE_INTERVAL_SEC));
        long now = System.currentTimeMillis();
        if (now - lastRunAt < interval * 1000L) {
            return;
        }
        if (!taskLock.tryAcquire("server-probe", Duration.ofSeconds(interval))) {
            return;
        }
        List<Server> servers = serverMapper.selectList(Wrappers.<Server>lambdaQuery());
        if (!gate.tryStart(servers.size())) {
            return;
        }
        lastRunAt = now;
        for (Server server : servers) {
            try {
                executor.execute(() -> {
                    try {
                        probeOne(server);
                    } finally {
                        gate.completeOne();
                    }
                });
            } catch (RuntimeException e) {
                gate.completeOne();
                log.warn("提交探活任务失败 serverId={}：{}", server.getId(), e.getMessage());
            }
        }
        log.debug("本轮探活已提交 {} 台服务器", servers.size());
    }

    private void probeOne(Server server) {
        boolean ok;
        String version = null;
        if (server.getAccessType() == AccessType.AGENT) {
            AgentHttpClient.Health health = agentHttpClient.healthz(server);
            ok = health.ok();
            version = health.version();
        } else {
            ok = probeSsh(server);
        }
        if (ok) {
            markSuccess(server, version);
        } else {
            markFailure(server);
        }
    }

    private boolean probeSsh(Server server) {
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            // 存量 SSH 服务器缺少主机信息时顺带补齐（新纳管服务器在创建/编辑时已采集）
            if (!StringUtils.hasText(server.getOsName())
                    || !StringUtils.hasText(server.getCpuArch())
                    || server.getCpuCores() == null) {
                HostMeta meta = HostMeta.parse(channel.execute(new RemoteCommand.SystemInfo()));
                if (meta != null) {
                    var update = Wrappers.<Server>lambdaUpdate().eq(Server::getId, server.getId());
                    if (meta.osName() != null) {
                        update.set(Server::getOsName, meta.osName());
                    }
                    if (meta.cpuArch() != null) {
                        update.set(Server::getCpuArch, meta.cpuArch());
                    }
                    if (meta.cpuCores() != null) {
                        update.set(Server::getCpuCores, meta.cpuCores());
                    }
                    serverMapper.update(null, update);
                }
            }
            return true;
        } catch (Exception e) {
            log.debug("SSH 探活失败 serverId={}：{}", server.getId(), e.getMessage());
            return false;
        }
    }

    /** 连续失败后的状态：曾在线（ONLINE/LOST）保持失联，从未在线才落离线。 */
    static OnlineStatus statusAfterFailure(OnlineStatus current, int failCount) {
        if (failCount < FAIL_THRESHOLD) {
            return current;
        }
        return current == OnlineStatus.ONLINE || current == OnlineStatus.LOST
                ? OnlineStatus.LOST : OnlineStatus.OFFLINE;
    }

    /** 探活结果不能刷新 update_time（审计字段只应被人工操作改动），所以用显式 SET。 */
    void markSuccess(Server server, String agentVersion) {
        var update = Wrappers.<Server>lambdaUpdate()
                .eq(Server::getId, server.getId())
                .set(Server::getOnlineStatus, OnlineStatus.ONLINE)
                .set(Server::getFailCount, 0)
                .set(Server::getLastHeartbeatTime, LocalDateTime.now().withNano(0));
        if (agentVersion != null && !agentVersion.isBlank()) {
            update.set(Server::getAgentVersion, agentVersion);
        }
        serverMapper.update(null, update);
    }

    void markFailure(Server server) {
        int failCount = (server.getFailCount() == null ? 0 : server.getFailCount()) + 1;
        OnlineStatus status = statusAfterFailure(server.getOnlineStatus(), failCount);
        serverMapper.update(null, Wrappers.<Server>lambdaUpdate()
                .eq(Server::getId, server.getId())
                .set(Server::getFailCount, failCount)
                .set(Server::getOnlineStatus, status));
        log.warn("服务器探活失败 {}（{}），连续 {} 次", server.getServerName(), server.getHostIp(), failCount);
    }
}
