package com.tang.wcg.omp.common.concurrent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 定时任务分布式锁：同一轮任务只允许一个平台实例执行。
 * <p>
 * 锁按任务名 + TTL 抢占，成功者执行本轮；其他实例跳过。Redis 故障时按单实例兜底继续执行——
 * 宁可多跑一轮，也不能让探活、采集和清理整体停摆。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledTaskLock {

    private static final String PREFIX = "omp:sched:lock:";

    private final StringRedisTemplate redis;

    public boolean tryAcquire(String task, Duration ttl) {
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(PREFIX + task, "1", ttl);
            return Boolean.TRUE.equals(acquired);
        } catch (Exception e) {
            log.warn("定时任务锁不可用，按单实例兜底执行 {}：{}", task, e.getMessage());
            return true;
        }
    }
}