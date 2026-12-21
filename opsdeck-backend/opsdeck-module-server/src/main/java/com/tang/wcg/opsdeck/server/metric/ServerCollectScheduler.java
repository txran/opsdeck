package com.tang.wcg.opsdeck.server.metric;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.concurrent.RoundGate;
import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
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

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 指标采集与清理（技术设计 7.6）。
 * <p>
 * SSH 与 Agent 都由平台主动拉取：SSH 执行组合命令，Agent 走 GET /metrics，
 * 差异只在 RemoteChannel 实现。采集间隔与开关来自 opsdeck_sys_config；用固定 10 秒 tick
 * 累计到配置间隔才跑一轮，避免每次查库。
 * <p>
 * 采集失败只记日志，不改在线状态——探活由 AgentHealthProbe 统一维护。
 */
@Slf4j
@Component
public class ServerCollectScheduler {

    private static final long TICK_MS = 10_000;

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final MetricService metricService;
    private final SysConfigService sysConfigService;
    private final ThreadPoolTaskExecutor executor;
    private final ScheduledTaskLock taskLock;
    private final RoundGate gate = new RoundGate();
    private volatile long lastRunAt;

    public ServerCollectScheduler(ServerMapper serverMapper,
                                  RemoteChannelFactory channelFactory,
                                  MetricService metricService,
                                  SysConfigService sysConfigService,
                                  @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor,
                                  ScheduledTaskLock taskLock) {
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.metricService = metricService;
        this.sysConfigService = sysConfigService;
        this.executor = executor;
        this.taskLock = taskLock;
    }

    @Scheduled(initialDelay = 15_000, fixedDelay = TICK_MS)
    public void collectTick() {
        if (!sysConfigService.getBool(SysConfigKeys.METRIC_COLLECT_ENABLED)) {
            return;
        }
        int interval = Math.max(10, sysConfigService.getInt(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC));
        long now = System.currentTimeMillis();
        if (now - lastRunAt < interval * 1000L) {
            return;
        }
        if (!taskLock.tryAcquire("metric-collect", Duration.ofSeconds(interval))) {
            return;
        }
        List<Server> servers = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                .eq(Server::getOnlineStatus, OnlineStatus.ONLINE));
        if (!gate.tryStart(servers.size())) {
            log.debug("上一轮指标采集尚未结束，跳过本轮");
            return;
        }
        lastRunAt = now;
        for (Server server : servers) {
            try {
                executor.execute(() -> {
                    try {
                        collectOne(server);
                    } finally {
                        gate.completeOne();
                    }
                });
            } catch (RuntimeException e) {
                gate.completeOne();
                log.warn("提交指标采集任务失败 serverId={}：{}", server.getId(), e.getMessage());
            }
        }
        log.debug("本轮指标采集已提交 {} 台在线服务器", servers.size());
    }

    private void collectOne(Server server) {
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            MetricSample sample = channel.metrics();
            if (sample == null) {
                log.warn("指标采集无有效输出 serverId={}", server.getId());
                return;
            }
            metricService.record(server.getId(), sample);
        } catch (Exception e) {
            log.warn("指标采集失败 serverId={}：{}", server.getId(), e.getMessage());
        }
    }

    /** 每小时第 5 分钟聚合上一个小时 */
    @Scheduled(cron = "0 5 * * * ?")
    public void aggregateLastHour() {
        if (!taskLock.tryAcquire("metric-aggregate", Duration.ofMinutes(30))) {
            return;
        }
        LocalDateTime lastHour = LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.HOURS);
        try {
            metricService.aggregateHour(lastHour);
        } catch (Exception e) {
            log.error("小时聚合失败 hour={}", lastHour, e);
        }
    }

    /** 每天 02:10 清理原始值 */
    @Scheduled(cron = "0 10 2 * * ?")
    public void cleanupRaw() {
        if (!taskLock.tryAcquire("metric-cleanup-raw", Duration.ofHours(2))) {
            return;
        }
        try {
            metricService.cleanupRaw();
        } catch (Exception e) {
            log.error("清理原始指标失败", e);
        }
    }

    /** 每天 02:20 清理小时聚合 */
    @Scheduled(cron = "0 20 2 * * ?")
    public void cleanupHourly() {
        if (!taskLock.tryAcquire("metric-cleanup-hourly", Duration.ofHours(1))) {
            return;
        }
        try {
            metricService.cleanupHourly();
        } catch (Exception e) {
            log.error("清理聚合指标失败", e);
        }
    }
}
