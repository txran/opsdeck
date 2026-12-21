package com.tang.wcg.opsdeck.common.concurrent;

import com.tang.wcg.opsdeck.common.util.RedisUtil;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 多实例部署时同一轮定时任务只能有一个实例执行；Redis 故障时按单实例兜底继续跑，
 * 不能因为锁不可用就让探活/采集整体停摆。
 */
class ScheduledTaskLockTest {

    @Test
    void acquiresWhenRedisAllows() {
        RedisUtil redis = mock(RedisUtil.class);
        when(redis.setIfAbsent("opsdeck:sched:lock:probe", "1", Duration.ofSeconds(30))).thenReturn(true);

        assertTrue(new ScheduledTaskLock(redis).tryAcquire("probe", Duration.ofSeconds(30)));
        verify(redis).setIfAbsent("opsdeck:sched:lock:probe", "1", Duration.ofSeconds(30));
    }

    @Test
    void skipsWhenAnotherInstanceHoldsTheLock() {
        RedisUtil redis = mock(RedisUtil.class);
        when(redis.setIfAbsent("opsdeck:sched:lock:probe", "1", Duration.ofSeconds(30))).thenReturn(false);

        assertFalse(new ScheduledTaskLock(redis).tryAcquire("probe", Duration.ofSeconds(30)));
    }

    @Test
    void runsOnRedisFailureAsSingleInstanceFallback() {
        RedisUtil redis = mock(RedisUtil.class);
        when(redis.setIfAbsent("opsdeck:sched:lock:probe", "1", Duration.ofSeconds(30)))
                .thenThrow(new RedisConnectionFailureException("redis down"));

        assertTrue(new ScheduledTaskLock(redis).tryAcquire("probe", Duration.ofSeconds(30)));
    }
}
