package com.tang.wcg.opsdeck.server.agent;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.server.channel.HostMeta;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * SSH 服务器主机信息每日同步：操作系统、CPU 架构与核数基本不变，每天刷新一次快照；
 * Agent 服务器信息由注册时上报，不在此同步范围内。
 */
@Slf4j
@Component
public class HostMetaSyncScheduler {

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final ScheduledTaskLock taskLock;
    private final ThreadPoolTaskExecutor executor;

    public HostMetaSyncScheduler(ServerMapper serverMapper,
                                 RemoteChannelFactory channelFactory,
                                 ScheduledTaskLock taskLock,
                                 @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.taskLock = taskLock;
        this.executor = executor;
    }

    /** 每天 03:15 同步一次；多实例用 Redis 锁保证只跑一轮 */
    @Scheduled(cron = "0 15 3 * * ?")
    public void syncDaily() {
        if (!taskLock.tryAcquire("host-meta-sync", Duration.ofMinutes(30))) {
            return;
        }
        List<Server> servers = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                .in(Server::getAccessType, AccessType.SSH_PASSWORD, AccessType.SSH_KEY));
        for (Server server : servers) {
            try {
                executor.execute(() -> syncOne(server));
            } catch (RuntimeException e) {
                log.warn("提交主机信息同步任务失败 serverId={}：{}", server.getId(), e.getMessage());
            }
        }
        log.debug("本轮主机信息同步已提交 {} 台服务器", servers.size());
    }

    /** 同步单台 SSH 服务器；信息有变化时只更新变化列，返回是否发生更新 */
    boolean syncOne(Server server) {
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            HostMeta meta = HostMeta.parse(channel.execute(new RemoteCommand.SystemInfo()));
            if (meta == null) {
                return false;
            }
            String os = meta.osName() != null ? meta.osName() : server.getOsName();
            String arch = meta.cpuArch() != null ? meta.cpuArch() : server.getCpuArch();
            Integer cores = meta.cpuCores() != null ? meta.cpuCores() : server.getCpuCores();
            boolean changed = !Objects.equals(os, server.getOsName())
                    || !Objects.equals(arch, server.getCpuArch())
                    || !Objects.equals(cores, server.getCpuCores());
            if (!changed) {
                return false;
            }
            serverMapper.update(null, Wrappers.<Server>lambdaUpdate()
                    .eq(Server::getId, server.getId())
                    .set(Server::getOsName, os)
                    .set(Server::getCpuArch, arch)
                    .set(Server::getCpuCores, cores));
            log.info("已同步服务器主机信息 serverId={} os={} arch={} cores={}",
                    server.getId(), os, arch, cores);
            return true;
        } catch (Exception e) {
            log.debug("同步主机信息失败 serverId={}：{}", server.getId(), e.getMessage());
            return false;
        }
    }
}
