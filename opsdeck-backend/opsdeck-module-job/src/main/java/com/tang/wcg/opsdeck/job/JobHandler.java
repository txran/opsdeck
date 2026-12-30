package com.tang.wcg.opsdeck.job;

/**
 * 定时任务执行体。调度、加锁与异常兜底由 {@link JobRunner} 统一处理。
 */
public interface JobHandler {

    String jobKey();

    void execute();
}
