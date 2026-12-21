package com.tang.wcg.opsdeck.common.concurrent;

import com.tang.wcg.opsdeck.common.util.RedisUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 定时任务分布式锁：同一轮任务只允许一个平台实例执行。
 * <p>
 * 锁按任务名 + TTL 抢占，成功者执行本轮；其他实例跳过。TTL 由 Redis 服务端计时，
 * 不受实例本机时钟偏差影响：高频任务传执行间隔，每日任务传触发去重窗口。
 * Redis 故障时按单实例兜底继续执行——宁可多跑一轮，也不能让探活、采集和清理整体停摆。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledTaskLock {

    private static final String PREFIX = "opsdeck:sched:lock:";

    private final RedisUtil redis;

    public boolean tryAcquire(String task, Duration ttl) {
        try {
            return redis.setIfAbsent(PREFIX + task, "1", ttl);
        } catch (Exception e) {
            log.warn("定时任务锁不可用，按单实例兜底执行 {}：{}", task, e.getMessage());
            return true;
        }
    }
}
