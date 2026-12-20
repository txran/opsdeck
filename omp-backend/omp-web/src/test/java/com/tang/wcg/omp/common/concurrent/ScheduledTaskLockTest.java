package com.tang.wcg.omp.common.concurrent;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 多实例部署时同一轮定时任务只能有一个实例执行；Redis 故障时按单实例兜底继续跑，
 * 不能因为锁不可用就让探活/采集整体停摆。
 */
class ScheduledTaskLockTest {

    @Test
    void acquiresWhenRedisAllows() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(eq("omp:sched:lock:probe"), eq("1"), eq(Duration.ofSeconds(30))))
                .thenReturn(true);

        assertTrue(new ScheduledTaskLock(redis).tryAcquire("probe", Duration.ofSeconds(30)));
    }

    @Test
    void skipsWhenAnotherInstanceHoldsTheLock() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.setIfAbsent(anyString(), anyString(), eq(Duration.ofSeconds(30))))
                .thenReturn(false);

        assertFalse(new ScheduledTaskLock(redis).tryAcquire("probe", Duration.ofSeconds(30)));
    }

    @Test
    void interval_gate_acquires_when_redis_allows() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(), anyList(), any())).thenReturn(1L);

        assertTrue(new ScheduledTaskLock(redis).tryAcquireWithin("probe", Duration.ofSeconds(30)));
    }

    @Test
    void interval_gate_skips_within_interval() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(), anyList(), any())).thenReturn(0L);

        assertFalse(new ScheduledTaskLock(redis).tryAcquireWithin("probe", Duration.ofSeconds(30)));
    }

    @Test
    void runsOnRedisFailureAsSingleInstanceFallback() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("redis down"));

        assertTrue(new ScheduledTaskLock(redis).tryAcquire("probe", Duration.ofSeconds(30)));
    }
}