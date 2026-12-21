package com.tang.wcg.opsdeck.common.concurrent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 异步批次闸门：提交任务前把闸门置为「有任务在跑」，每完成一个任务减一，
 * 减到 0 才允许下一轮提交。定时任务只提交不同步等待，靠它防止两轮重叠。
 */
public final class RoundGate {

    private final AtomicInteger pending = new AtomicInteger();

    /**
     * 尝试开始一轮。
     *
     * @param tasks 本轮要提交的任务数；0 表示空轮，直接返回 false
     * @return true 表示闸门已占用，调用方应提交任务并在每个任务结束后调用 {@link #completeOne()}
     */
    public boolean tryStart(int tasks) {
        if (tasks <= 0) {
            return false;
        }
        synchronized (this) {
            if (pending.get() > 0) {
                return false;
            }
            pending.set(tasks);
            return true;
        }
    }

    /** 一个任务结束（成功、失败或提交失败都要调用） */
    public void completeOne() {
        synchronized (this) {
            if (pending.get() > 0) {
                pending.decrementAndGet();
            }
        }
    }
}
