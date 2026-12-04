package com.tang.wcg.omp.server.metric;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.common.config.ExecutorConfig;
import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.server.channel.ExecResult;
import com.tang.wcg.omp.server.channel.RemoteChannel;
import com.tang.wcg.omp.server.channel.RemoteChannelFactory;
import com.tang.wcg.omp.server.channel.RemoteCommand;
import com.tang.wcg.omp.server.manage.AccessType;
import com.tang.wcg.omp.server.manage.OnlineStatus;
import com.tang.wcg.omp.server.manage.Server;
import com.tang.wcg.omp.server.manage.ServerMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 指标采集与在线状态探测（技术设计 7.6）。
 * <p>
 * SSH 模式的服务器由平台定时拉取；Agent 模式的数据随心跳上报，这里不处理，避免两条路径互相覆盖。
 * 100 台服务器一轮约 20~30 秒，采集间隔默认 60 秒，所以上一轮没跑完时跳过本轮，不叠加。
 */
@Slf4j
@Component
public class ServerCollectScheduler {

    /** SSH 连续失败达到该次数判定离线 */
    private static final int OFFLINE_FAIL_THRESHOLD = 3;

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final MetricService metricService;
    private final OmpProperties properties;
    private final ThreadPoolTaskExecutor executor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public ServerCollectScheduler(ServerMapper serverMapper,
                                  RemoteChannelFactory channelFactory,
                                  MetricService metricService,
                                  OmpProperties properties,
                                  @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.metricService = metricService;
        this.properties = properties;
        this.executor = executor;
    }

    /** 每轮采集：SSH 服务器逐个采集指标，顺带确认在线状态 */
    @Scheduled(initialDelay = 15_000, fixedDelayString = "#{${omp.metric.collect-interval-sec:60} * 1000}")
    public void collectSshServers() {
        if (!running.compareAndSet(false, true)) {
            log.debug("上一轮指标采集尚未结束，跳过本轮");
            return;
        }
        try {
            List<Server> servers = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                    .eq(Server::getAccessType, AccessType.SSH_PASSWORD)
                    .or()
                    .eq(Server::getAccessType, AccessType.SSH_KEY));
            for (Server server : servers) {
                executor.execute(() -> collectOne(server));
            }
            log.debug("本轮指标采集已提交 {} 台 SSH 服务器", servers.size());
        } finally {
            running.set(false);
        }
    }

    private void collectOne(Server server) {
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            ExecResult result = channel.execute(new RemoteCommand.MetricSample());
            MetricSample sample = MetricParser.parse(result);
            if (sample == null) {
                markFailure(server, "指标采集命令无有效输出，exit=" + result.exitStatus());
                return;
            }
            metricService.record(server.getId(), sample);
            markSuccess(server);
        } catch (Exception e) {
            markFailure(server, e.getMessage());
        }
    }

    private void markSuccess(Server server) {
        boolean needUpdate = server.getOnlineStatus() != OnlineStatus.ONLINE
                || (server.getFailCount() != null && server.getFailCount() > 0);
        if (needUpdate) {
            Server update = new Server();
            update.setId(server.getId());
            update.setOnlineStatus(OnlineStatus.ONLINE);
            update.setFailCount(0);
            serverMapper.updateById(update);
        }
    }

    private void markFailure(Server server, String reason) {
        int failCount = (server.getFailCount() == null ? 0 : server.getFailCount()) + 1;
        Server update = new Server();
        update.setId(server.getId());
        update.setFailCount(failCount);
        if (failCount >= OFFLINE_FAIL_THRESHOLD) {
            update.setOnlineStatus(OnlineStatus.OFFLINE);
        }
        serverMapper.updateById(update);
        log.warn("服务器 {}（{}）采集失败，连续 {} 次：{}", server.getServerName(), server.getHostIp(), failCount, reason);
    }

    /**
     * Agent 失联判定（技术设计 7.2）：心跳时间超过 lostAfterSec 即标记失联。
     * Redis 的心跳键只用于快速判断，这里以数据库时间为准，平台重启后也能正确判定。
     */
    @Scheduled(initialDelay = 30_000, fixedDelay = 30_000)
    public void markLostAgents() {
        LocalDateTime deadline = LocalDateTime.now().minusSeconds(properties.getAgent().getLostAfterSec());
        List<Server> candidates = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                .eq(Server::getAccessType, AccessType.AGENT)
                .eq(Server::getOnlineStatus, OnlineStatus.ONLINE));
        for (Server server : candidates) {
            LocalDateTime heartbeat = server.getLastHeartbeatTime();
            if (heartbeat == null || heartbeat.isBefore(deadline)) {
                Server update = new Server();
                update.setId(server.getId());
                update.setOnlineStatus(OnlineStatus.LOST);
                serverMapper.updateById(update);
                log.warn("Agent 失联：服务器 {}（{}），最后心跳 {}",
                        server.getServerName(), server.getHostIp(), heartbeat);
            }
        }
    }

    /** 每小时第 5 分钟聚合上一个小时 */
    @Scheduled(cron = "0 5 * * * ?")
    public void aggregateLastHour() {
        LocalDateTime lastHour = LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.HOURS);
        try {
            metricService.aggregateHour(lastHour);
        } catch (Exception e) {
            log.error("小时聚合失败 hour={}", lastHour, e);
        }
    }

    /** 每天 03:20 清理过期数据 */
    @Scheduled(cron = "0 20 3 * * ?")
    public void cleanup() {
        try {
            metricService.cleanup();
        } catch (Exception e) {
            log.error("清理过期指标失败", e);
        }
    }
}
