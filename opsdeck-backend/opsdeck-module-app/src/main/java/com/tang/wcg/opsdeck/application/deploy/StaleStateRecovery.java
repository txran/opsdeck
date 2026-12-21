package com.tang.wcg.opsdeck.application.deploy;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 启动时的状态修复（技术设计 7.4「平台重启」）。
 * <p>
 * 平台异常退出时，进行中的任务与实例会停在中间态。启动时把它们标成「已中断」与「状态未知」，
 * 由用户重试，避免页面一直显示「进行中」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StaleStateRecovery {

    private final DeployTaskMapper taskMapper;
    private final DeployItemMapper itemMapper;
    private final AppInstanceMapper instanceMapper;

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        DeployTask taskPatch = new DeployTask();
        taskPatch.setTaskStatus(DeployTask.TaskStatus.INTERRUPTED);
        taskPatch.setEndTime(LocalDateTime.now().withNano(0));
        int tasks = taskMapper.update(taskPatch, Wrappers.<DeployTask>lambdaUpdate()
                .eq(DeployTask::getTaskStatus, DeployTask.TaskStatus.RUNNING));

        DeployItem itemPatch = new DeployItem();
        itemPatch.setItemStatus(DeployItem.ItemStatus.FAIL);
        itemPatch.setErrorMsg("平台重启导致执行中断，请重试");
        int items = itemMapper.update(itemPatch, Wrappers.<DeployItem>lambdaUpdate()
                .in(DeployItem::getItemStatus, DeployItem.ItemStatus.PENDING, DeployItem.ItemStatus.RUNNING));

        AppInstance instancePatch = new AppInstance();
        instancePatch.setInstStatus(AppInstance.InstanceStatus.UNKNOWN);
        int instances = instanceMapper.update(instancePatch, Wrappers.<AppInstance>lambdaUpdate()
                .in(AppInstance::getInstStatus,
                        AppInstance.InstanceStatus.DEPLOYING,
                        AppInstance.InstanceStatus.STOPPING));

        if (tasks > 0 || items > 0 || instances > 0) {
            log.warn("已修复上次异常退出遗留的状态：任务 {}，任务项 {}，实例 {}", tasks, items, instances);
        }
    }
}
