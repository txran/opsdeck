package com.tang.wcg.opsdeck.application.deploy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 部署失败后的恢复决策：只在旧实例原本在运行、且本次确实停过它时才恢复。
 * 传输入口（上传/校验 MD5）失败时 jar 还没替换，也必须把旧实例拉起来。
 */
class DeployRecoveryActionTest {

    @Test
    void noRecoveryWhenOldInstanceWasNotRunning() {
        assertEquals(DeployWorker.RecoveryAction.NONE,
                DeployWorker.recoveryAction(false, false, false));
        assertEquals(DeployWorker.RecoveryAction.NONE,
                DeployWorker.recoveryAction(false, true, true));
    }

    @Test
    void restartsOldInstanceWhenFailureHappensBeforeJarReplaced() {
        assertEquals(DeployWorker.RecoveryAction.RESTART_ONLY,
                DeployWorker.recoveryAction(true, false, true));
        assertEquals(DeployWorker.RecoveryAction.RESTART_ONLY,
                DeployWorker.recoveryAction(true, false, false));
    }

    @Test
    void restoresBackupBeforeRestartWhenJarWasReplaced() {
        assertEquals(DeployWorker.RecoveryAction.RESTORE_AND_RESTART,
                DeployWorker.recoveryAction(true, true, true));
    }

    @Test
    void cannotRestoreWithoutBackupAfterJarWasReplaced() {
        assertEquals(DeployWorker.RecoveryAction.UNRECOVERABLE,
                DeployWorker.recoveryAction(true, true, false));
    }
}
