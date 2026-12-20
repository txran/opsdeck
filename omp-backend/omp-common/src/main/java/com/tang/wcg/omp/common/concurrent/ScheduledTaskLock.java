package com.tang.wcg.omp.common.concurrent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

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

    /**
     * 高频 tick 任务按「上次执行时间 + 间隔」门控，时间取 Redis 服务器 TIME，
     * 不依赖各实例本机时钟：即使实例间时钟或触发相位差几十秒，同一间隔内也只执行一轮。
     */
    private static final DefaultRedisScript<Long> INTERVAL_SCRIPT = new DefaultRedisScript<>("""
            local now = redis.call('TIME')
            local nowMs = tonumber(now[1]) * 1000 + math.floor(tonumber(now[2]) / 1000)
            local last = tonumber(redis.call('GET', KEYS[1]) or '-1')
            local interval = tonumber(ARGV[1])
            if last >= 0 and nowMs - last < interval then
                return 0
            end
            redis.call('SET', KEYS[1], tostring(nowMs), 'PX', interval * 2)
            return 1
            """, Long.class);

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

    /** 适合探活/采集等高频任务：以 Redis 服务器时间判断距上次执行是否已满 interval */
    public boolean tryAcquireWithin(String task, Duration interval) {
        try {
            Long acquired = redis.execute(INTERVAL_SCRIPT,
                    List.of(PREFIX + task + ":last"),
                    String.valueOf(interval.toMillis()));
            return acquired != null && acquired == 1L;
        } catch (Exception e) {
            log.warn("定时任务间隔锁不可用，按单实例兜底执行 {}：{}", task, e.getMessage());
            return true;
        }
    }
}