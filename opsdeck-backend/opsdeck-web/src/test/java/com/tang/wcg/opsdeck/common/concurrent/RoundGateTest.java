package com.tang.wcg.opsdeck.common.concurrent;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundGateTest {

    @Test
    void rejectsNextRoundUntilEverySubmittedTaskCompletes() {
        RoundGate gate = new RoundGate();

        assertTrue(gate.tryStart(3));

        assertFalse(gate.tryStart(1), "上一轮还有任务在跑时不能再提交新一轮");
        gate.completeOne();
        gate.completeOne();
        assertFalse(gate.tryStart(1), "还剩一个任务时仍应拒绝");

        gate.completeOne();
        assertTrue(gate.tryStart(1), "全部完成后应允许下一轮");
    }

    @Test
    void emptyRoundLeavesGateIdle() {
        RoundGate gate = new RoundGate();
        assertFalse(gate.tryStart(0));
        assertTrue(gate.tryStart(1));
    }
}
