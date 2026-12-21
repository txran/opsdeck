package com.tang.wcg.opsdeck.application.instance;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 实例状态巡检（技术设计 7.7）。
 * <p>
 * 每 30 秒一轮，每台服务器只发一条命令检查它上面所有实例，避免 500 个实例跑 500 条命令。
 * SSH 与 Agent 接入都走这里：RemoteChannelFactory 会按服务器的接入方式选择通道。
 * <p>
 * 有人在服务器上手工杀了进程，状态会在一个巡检周期内变成「异常退出」并写发布记录。
 */
@Slf4j
@Component
public class InstanceStatusScheduler {

    private final AppInstanceMapper instanceMapper;
    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final InstanceService instanceService;
    private final ThreadPoolTaskExecutor executor;
    private final ScheduledTaskLock taskLock;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public InstanceStatusScheduler(AppInstanceMapper instanceMapper,
                                   ServerMapper serverMapper,
                                   RemoteChannelFactory channelFactory,
                                   InstanceService instanceService,
                                   @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor,
                                   ScheduledTaskLock taskLock) {
        this.instanceMapper = instanceMapper;
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.instanceService = instanceService;
        this.executor = executor;
        this.taskLock = taskLock;
    }

    @Scheduled(initialDelay = 20_000, fixedDelay = 30_000)
    public void check() {
        if (!taskLock.tryAcquire("instance-status", Duration.ofSeconds(30))) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            List<AppInstance> expected = instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                    .in(AppInstance::getInstStatus,
                            AppInstance.InstanceStatus.RUNNING,
                            AppInstance.InstanceStatus.STARTING));
            if (expected.isEmpty()) {
                return;
            }
            Map<Long, List<AppInstance>> byServer = expected.stream()
                    .collect(Collectors.groupingBy(AppInstance::getServerId));
            for (Map.Entry<Long, List<AppInstance>> entry : byServer.entrySet()) {
                executor.execute(() -> checkServer(entry.getKey(), entry.getValue()));
            }
        } finally {
            running.set(false);
        }
    }

    private void checkServer(Long serverId, List<AppInstance> instances) {
        Server server = serverMapper.selectById(serverId);
        if (server == null) {
            return;
        }
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            List<String> dirs = instances.stream().map(AppInstance::getInstallDir).toList();
            ExecResult result = channel.execute(new RemoteCommand.ProcCheckMulti(dirs));
            if (!result.isOk() || result.stdout() == null) {
                log.debug("状态巡检无有效输出 serverId={}", serverId);
                return;
            }
            Map<String, Boolean> alive = parse(result.stdout());
            for (AppInstance instance : instances) {
                Boolean isAlive = alive.get(instance.getInstallDir());
                if (isAlive == null) {
                    continue;
                }
                if (isAlive) {
                    if (instance.getInstStatus() == AppInstance.InstanceStatus.STARTING) {
                        instanceService.markRunning(instance.getId(), instance.getPid());
                    }
                } else {
                    instanceService.markAbnormalExit(instance, "巡检发现进程已不存在（可能被手工停止）");
                }
            }
        } catch (Exception e) {
            // 服务器离线或认证失败：本轮跳过，不改变实例状态（EX-11 服务器失联时状态待确认）
            log.debug("状态巡检跳过 serverId={}：{}", serverId, e.getMessage());
        }
    }

    /** 解析「安装目录|RUNNING」形式的输出 */
    private static Map<String, Boolean> parse(String stdout) {
        Map<String, Boolean> result = new HashMap<>();
        for (String line : stdout.split("\n")) {
            String text = line.trim();
            int idx = text.lastIndexOf('|');
            if (idx <= 0) {
                continue;
            }
            String dir = text.substring(0, idx);
            result.put(dir, "RUNNING".equalsIgnoreCase(text.substring(idx + 1).trim()));
        }
        return result;
    }
}
