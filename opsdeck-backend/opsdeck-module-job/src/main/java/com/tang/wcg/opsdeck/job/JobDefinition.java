package com.tang.wcg.opsdeck.job;

import java.time.Duration;

/**
 * 代码定义的任务元数据：允许范围与锁 TTL 不落库（ADR-019，沿用 ADR-016 思路）。
 * <p>
 * INTERVAL 任务的锁 TTL 为 null，运行时取间隔秒数；CRON 任务使用固定去重窗口。
 */
public record JobDefinition(
        String key,
        String name,
        JobGroup group,
        ScheduleType type,
        String defaultExpr,
        Integer minSeconds,
        Integer maxSeconds,
        Duration lockTtl,
        String description
) {
}
