package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.application.instance.AppInstance;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 恢复流程把旧实例重新拉起后，实例状态要回到「运行中」；
 * 任务本身仍记为失败，但不能让页面显示一个实际正在跑的进程为「部署失败」。
 */
class DeployRecoveryStatusTest {

    @Test
    void recoveredInstanceIsRunning() {
        assertEquals(AppInstance.InstanceStatus.RUNNING,
                DeployWorker.statusAfterRecovery(true));
    }

    @Test
    void failedRecoveryStaysDeployFailed() {
        assertEquals(AppInstance.InstanceStatus.DEPLOY_FAILED,
                DeployWorker.statusAfterRecovery(false));
    }
}