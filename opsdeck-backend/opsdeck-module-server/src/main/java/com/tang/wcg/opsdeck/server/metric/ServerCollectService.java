package com.tang.wcg.opsdeck.server.metric;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.concurrent.RoundGate;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 指标采集执行体（技术设计 7.6）。调度与间隔配置由 opsdeck-module-job 负责。
 * <p>
 * SSH 与 Agent 都由平台主动拉取：SSH 执行组合命令，Agent 走 GET /metrics，
 * 差异只在 RemoteChannel 实现。采集失败只记日志，不改在线状态——探活由
 * AgentHealthProbe 统一维护。
 */
@Slf4j
@Component
public class ServerCollectService {

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final MetricService metricService;
    private final ThreadPoolTaskExecutor executor;
    private final RoundGate gate = new RoundGate();

    public ServerCollectService(ServerMapper serverMapper,
                                RemoteChannelFactory channelFactory,
                                MetricService metricService,
                                @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.metricService = metricService;
        this.executor = executor;
    }

    public void collectRound() {
        List<Server> servers = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                .eq(Server::getOnlineStatus, OnlineStatus.ONLINE));
        if (!gate.tryStart(servers.size())) {
            log.debug("上一轮指标采集尚未结束，跳过本轮");
            return;
        }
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
}
