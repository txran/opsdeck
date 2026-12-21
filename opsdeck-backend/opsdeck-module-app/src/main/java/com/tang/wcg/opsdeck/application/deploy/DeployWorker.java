package com.tang.wcg.opsdeck.application.deploy;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.InstanceLayout;
import com.tang.wcg.opsdeck.application.instance.InstanceOperator;
import com.tang.wcg.opsdeck.application.release.ReleaseRecord;
import com.tang.wcg.opsdeck.application.release.ReleaseRecordService;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.application.version.VersionStorage;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 部署任务的执行者（技术设计 7.4）。
 * <p>
 * 逐实例执行步骤链：停止旧实例 → 备份 → 传输并校验 → 生成脚本 → 启动 → 确认存活。
 * 传输之后的任一步失败都会用备份恢复并拉起原实例，尽量不让服务停在半路。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeployWorker {

    private final DeployTaskMapper taskMapper;
    private final DeployItemMapper itemMapper;
    private final AppMapper appMapper;
    private final AppInstanceMapper instanceMapper;
    private final AppVersionMapper versionMapper;
    private final ServerMapper serverMapper;
    private final VersionStorage versionStorage;
    private final RemoteChannelFactory channelFactory;
    private final InstanceOperator operator;
    private final ReleaseRecordService releaseService;
    private final DeployLockService lockService;
    private final OpsdeckProperties properties;

    /** 整个任务执行完毕后的收尾：汇总状态、释放幂等锁 */
    public void run(Long taskId) {
        DeployTask task = taskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        List<DeployItem> items = itemMapper.selectList(Wrappers.<DeployItem>lambdaQuery()
                .eq(DeployItem::getTaskId, taskId)
                .orderByAsc(DeployItem::getId));

        int success = 0;
        int fail = 0;
        for (DeployItem item : items) {
            if (item.getItemStatus() == DeployItem.ItemStatus.SUCCESS) {
                success++;
                continue;
            }
            boolean ok;
            try {
                ok = processItem(task, item);
            } catch (Exception e) {
                log.error("部署任务项异常 taskId={} itemId={}", taskId, item.getId(), e);
                failItem(item, e.getMessage());
                ok = false;
            }
            if (ok) {
                success++;
            } else {
                fail++;
            }
        }

        DeployTask update = new DeployTask();
        update.setId(taskId);
        update.setSuccessCount(success);
        update.setFailCount(fail);
        update.setEndTime(LocalDateTime.now().withNano(0));
        if (fail == 0) {
            update.setTaskStatus(DeployTask.TaskStatus.SUCCESS);
        } else if (success == 0) {
            update.setTaskStatus(DeployTask.TaskStatus.FAIL);
        } else {
            update.setTaskStatus(DeployTask.TaskStatus.PARTIAL_FAIL);
        }
        taskMapper.updateById(update);
        lockService.release(task, items);
        log.info("部署任务结束 taskId={} 成功 {} 失败 {}", taskId, success, fail);
    }

    /** 单个实例的步骤链 */
    private boolean processItem(DeployTask task, DeployItem item) {
        AppInstance instance = instanceMapper.selectById(item.getInstanceId());
        Server server = serverMapper.selectById(item.getServerId());
        App app = appMapper.selectById(task.getServiceId());
        AppVersion version = versionMapper.selectById(task.getVersionId());
        if (instance == null || server == null || app == null || version == null) {
            failItem(item, "任务数据不完整，实例或版本已被删除");
            return false;
        }

        DeployItem patch = new DeployItem();
        patch.setId(item.getId());
        patch.setItemStatus(DeployItem.ItemStatus.RUNNING);
        patch.setStartTime(LocalDateTime.now().withNano(0));
        itemMapper.updateById(patch);
        item.setItemStatus(DeployItem.ItemStatus.RUNNING);

        String installDir = instance.getInstallDir();
        boolean oldRunning = false;
        boolean backedUp = false;
        boolean transferred = false;

        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();

            step(item, DeployItem.Step.STOP_OLD, "检查并停止旧实例");
            // 建目录同时验证可写，后续的 tmp、backup、logs 都靠它
            requireOk(channel.execute(new RemoteCommand.DirWriteTest(installDir)), "创建实例目录失败");
            requireOk(channel.execute(new RemoteCommand.DirWriteTest(InstanceLayout.workDir(installDir) + "/tmp")),
                    "创建临时目录失败");

            oldRunning = operator.isRunning(channel, installDir);
            if (oldRunning) {
                boolean forced = operator.stop(channel, instance);
                step(item, DeployItem.Step.STOP_OLD, forced ? "已强制结束旧实例" : "旧实例已停止");
            } else {
                step(item, DeployItem.Step.STOP_OLD, "旧实例未在运行，跳过");
            }

            step(item, DeployItem.Step.BACKUP, "备份当前 jar");
            ExecResult backup = channel.execute(new RemoteCommand.BackupJar(installDir));
            backedUp = backup.isOk() && "OK".equalsIgnoreCase(backup.stdout().trim());
            step(item, DeployItem.Step.BACKUP, backedUp ? "已备份到 .work/backup/app.jar" : "无可备份的 jar，跳过");

            step(item, DeployItem.Step.TRANSFER, "上传 jar（" + humanSize(version.getFileSize()) + "）");
            String tmpJar = InstanceLayout.tmpJar(installDir);
            try (InputStream in = versionStorage.open(version)) {
                channel.upload(in, tmpJar);
            } catch (Exception e) {
                throw new IllegalStateException("上传 jar 失败：" + InstanceOperator.shorten(e.getMessage()));
            }
            ExecResult md5 = channel.execute(new RemoteCommand.Md5(tmpJar));
            String remoteMd5 = md5.stdout() == null ? "" : md5.stdout().trim();
            if (!md5.isOk() || !remoteMd5.equalsIgnoreCase(version.getFileMd5())) {
                throw new IllegalStateException("jar 校验失败：本地 " + version.getFileMd5() + "，远程 " + remoteMd5);
            }
            requireOk(channel.execute(new RemoteCommand.MoveFile(tmpJar, InstanceLayout.jarFile(installDir))),
                    "替换 app.jar 失败");
            transferred = true;
            step(item, DeployItem.Step.TRANSFER, "已替换 app.jar，MD5 校验通过");

            step(item, DeployItem.Step.SCRIPT, "生成启动脚本");
            instance.setVersionId(version.getId());
            operator.writeScripts(channel, instance);
            step(item, DeployItem.Step.SCRIPT, "已写入 .work/start.sh 与 .work/env.sh");

            step(item, DeployItem.Step.START, "启动");
            Integer pid = operator.start(channel, instance);
            step(item, DeployItem.Step.START, pid == null ? "已执行启动脚本" : "已启动，进程号 " + pid);

            step(item, DeployItem.Step.CONFIRM, "确认进程存活");
            if (!operator.confirmRunning(channel, installDir)) {
                // 起不来最常见的原因是端口占用、JDK 版本不对、jar 自身启动失败，
                // 直接把启动日志尾部带回任务里，省得用户再登机器翻文件
                String tail = logTail(channel, installDir);
                throw new IllegalStateException("启动后 " + properties.getDeploy().getConfirmMaxWaitSec()
                        + " 秒内未检测到进程"
                        + (tail.isBlank() ? "，请查看 .work/logs/stdout.log" : "，启动日志最后几行：\n" + tail));
            }
            step(item, DeployItem.Step.CONFIRM, "进程存活");

            AppInstance update = new AppInstance();
            update.setId(instance.getId());
            update.setVersionId(version.getId());
            update.setInstStatus(AppInstance.InstanceStatus.RUNNING);
            update.setPid(pid);
            update.setStartTime(LocalDateTime.now().withNano(0));
            instanceMapper.updateById(update);

            DeployItem done = new DeployItem();
            done.setId(item.getId());
            done.setItemStatus(DeployItem.ItemStatus.SUCCESS);
            done.setEndTime(LocalDateTime.now().withNano(0));
            itemMapper.updateById(done);

            releaseService.record(task.getDepartmentId(), task.getEnvironmentId(), task.getServiceId(), instance.getId(), version.getId(),
                    task.getTaskType() == DeployTask.TaskType.ROLLBACK
                            ? ReleaseRecord.ActionType.ROLLBACK : ReleaseRecord.ActionType.DEPLOY,
                    true, null);
            return true;
        } catch (Exception e) {
            String reason = InstanceOperator.shorten(rootMessage(e));
            appendLog(item, "失败：" + reason);
            RecoveryAction action = recoveryAction(oldRunning, transferred, backedUp);
            boolean recovered = action != RecoveryAction.NONE
                    && recover(task, item, server, instance, installDir, action);
            AppInstance update = new AppInstance();
            update.setId(instance.getId());
            update.setInstStatus(statusAfterRecovery(recovered));
            instanceMapper.updateById(update);

            failItem(item, reason);
            releaseService.record(task.getDepartmentId(), task.getEnvironmentId(), task.getServiceId(), instance.getId(), task.getVersionId(),
                    task.getTaskType() == DeployTask.TaskType.ROLLBACK
                            ? ReleaseRecord.ActionType.ROLLBACK : ReleaseRecord.ActionType.DEPLOY,
                    false, reason);
            return false;
        }
    }

    /** 失败后怎么处理旧实例：先决策，避免「上传失败但旧实例已停」留在半路。 */
    static RecoveryAction recoveryAction(boolean oldRunning, boolean transferred, boolean backedUp) {
        if (!oldRunning) {
            return RecoveryAction.NONE;
        }
        if (!transferred) {
            return RecoveryAction.RESTART_ONLY;
        }
        return backedUp ? RecoveryAction.RESTORE_AND_RESTART : RecoveryAction.UNRECOVERABLE;
    }

    /** 恢复成功说明旧进程实际在跑，实例状态要回到运行中；否则保持部署失败。 */
    static AppInstance.InstanceStatus statusAfterRecovery(boolean recovered) {
        return recovered ? AppInstance.InstanceStatus.RUNNING : AppInstance.InstanceStatus.DEPLOY_FAILED;
    }

    /** @return true 表示旧实例已恢复并被确认存活 */
    private boolean recover(DeployTask task, DeployItem item, Server server, AppInstance instance,
                            String installDir, RecoveryAction action) {
        if (action == RecoveryAction.UNRECOVERABLE) {
            step(item, DeployItem.Step.RECOVER, "jar 已替换但没有可用备份，无法自动恢复");
            return false;
        }
        step(item, DeployItem.Step.RECOVER, "开始恢复原版本");
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            if (action == RecoveryAction.RESTORE_AND_RESTART) {
                ExecResult restore = channel.execute(new RemoteCommand.RestoreJar(installDir));
                String restored = restore.stdout() == null ? "" : restore.stdout().trim();
                if ("MISSING".equalsIgnoreCase(restored)) {
                    // 首次部署时没有旧 jar 可回滚，不算异常，也不能覆盖掉真正的失败原因
                    step(item, DeployItem.Step.RECOVER, "没有可用备份（首次部署），跳过回滚");
                    return false;
                }
                if (!restore.isOk() || !"OK".equalsIgnoreCase(restored)) {
                    String detail = restore.stderr() == null || restore.stderr().isBlank()
                            ? restored : InstanceOperator.shorten(restore.stderr());
                    step(item, DeployItem.Step.RECOVER, "恢复失败：" + detail);
                    return false;
                }
                step(item, DeployItem.Step.RECOVER, "app.jar 已恢复");
            } else {
                // 失败发生在替换 jar 之前，app.jar 仍是原版本，直接重启即可
                step(item, DeployItem.Step.RECOVER, "app.jar 未替换，保持原版本");
            }
            operator.writeScripts(channel, instance);
            operator.start(channel, instance);
            boolean alive = operator.confirmRunning(channel, installDir);
            step(item, DeployItem.Step.RECOVER, alive ? "原实例已重新启动" : "原实例重启后未检测到进程，请人工处理");
            return alive;
        } catch (Exception e) {
            log.error("恢复原版本失败 taskId={} itemId={}", task.getId(), item.getId(), e);
            step(item, DeployItem.Step.RECOVER, "恢复过程出错：" + InstanceOperator.shorten(e.getMessage()));
            return false;
        }
    }

    /** 恢复动作：不恢复 / 只重启旧实例 / 先还原备份再重启 / 无备份不可恢复 */
    enum RecoveryAction {
        NONE, RESTART_ONLY, RESTORE_AND_RESTART, UNRECOVERABLE
    }

    private void failItem(DeployItem item, String reason) {
        DeployItem patch = new DeployItem();
        patch.setId(item.getId());
        patch.setItemStatus(DeployItem.ItemStatus.FAIL);
        patch.setErrorMsg(reason != null && reason.length() > 500 ? reason.substring(0, 500) : reason);
        patch.setEndTime(LocalDateTime.now().withNano(0));
        itemMapper.updateById(patch);
    }

    /** 追加一行步骤日志，并同步 current_step */
    private void step(DeployItem item, DeployItem.Step step, String message) {
        String line = "[" + LocalTime.now().withNano(0) + "] " + step.name() + " " + message + "\n";
        String log = (item.getStepLog() == null ? "" : item.getStepLog()) + line;
        item.setStepLog(log);
        item.setCurrentStep(step.name());
        DeployItem patch = new DeployItem();
        patch.setId(item.getId());
        patch.setStepLog(log);
        patch.setCurrentStep(step.name());
        itemMapper.updateById(patch);
    }

    /** 追加日志但不改变当前步骤，用于记录失败原因 */
    private void appendLog(DeployItem item, String message) {
        String line = "[" + LocalTime.now().withNano(0) + "] " + message + "\n";
        String log = (item.getStepLog() == null ? "" : item.getStepLog()) + line;
        item.setStepLog(log);
        DeployItem patch = new DeployItem();
        patch.setId(item.getId());
        patch.setStepLog(log);
        itemMapper.updateById(patch);
    }

    private static void requireOk(ExecResult result, String message) {
        if (!result.isOk()) {
            throw new IllegalStateException(message + "：" + InstanceOperator.shorten(result.stderr()));
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable current = e;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        if (current instanceof BizException biz) {
            message = biz.getMessage();
        }
        return message == null ? current.getClass().getSimpleName() : message;
    }

    private static String humanSize(Long bytes) {
        if (bytes == null) {
            return "未知大小";
        }
        if (bytes < 1024 * 1024) {
            return (bytes / 1024) + "KB";
        }
        return String.format("%.1fMB", bytes / 1024.0 / 1024.0);
    }

    /** 取启动日志最后 20 行用于失败提示；取不到就返回空串，不影响主流程 */
    private static String logTail(RemoteChannel channel, String installDir) {
        try {
            ExecResult result = channel.execute(new RemoteCommand.LogTail(installDir, 20));
            String out = result.stdout() == null ? "" : result.stdout().trim();
            return out.length() <= 1500 ? out : "…" + out.substring(out.length() - 1500);
        } catch (Exception e) {
            log.debug("读取启动日志失败 installDir={}", installDir, e);
            return "";
        }
    }
}
