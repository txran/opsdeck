package com.tang.wcg.opsdeck.job;

import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JobRunnerTest {

    @Test
    void acquiresIntervalLockWithIntervalTtl() {
        ScheduledTaskLock lock = mock(ScheduledTaskLock.class);
        JobHandler handler = handler(JobKeys.SERVER_PROBE);
        when(lock.tryAcquire(anyString(), any())).thenReturn(true);
        JobRunner runner = new JobRunner(lock, List.of(handler));

        runner.run(JobCatalog.get(JobKeys.SERVER_PROBE), "30");

        verify(lock).tryAcquire("server-probe", Duration.ofSeconds(30));
        verify(handler).execute();
    }

    @Test
    void skipsWhenLockNotAcquired() {
        ScheduledTaskLock lock = mock(ScheduledTaskLock.class);
        JobHandler handler = handler(JobKeys.METRIC_COLLECT);
        when(lock.tryAcquire(anyString(), any())).thenReturn(false);
        JobRunner runner = new JobRunner(lock, List.of(handler));

        runner.run(JobCatalog.get(JobKeys.METRIC_COLLECT), "60");

        verify(handler, never()).execute();
    }

    @Test
    void cronUsesDefinitionLockTtl() {
        ScheduledTaskLock lock = mock(ScheduledTaskLock.class);
        JobHandler handler = handler(JobKeys.AUDIT_CLEANUP);
        when(lock.tryAcquire(anyString(), any())).thenReturn(true);
        JobRunner runner = new JobRunner(lock, List.of(handler));

        runner.run(JobCatalog.get(JobKeys.AUDIT_CLEANUP), "0 30 2 * * ?");

        verify(lock).tryAcquire("audit-cleanup", Duration.ofMinutes(30));
    }

    @Test
    void swallowsHandlerException() {
        ScheduledTaskLock lock = mock(ScheduledTaskLock.class);
        JobHandler handler = handler(JobKeys.SERVER_PROBE);
        when(lock.tryAcquire(anyString(), any())).thenReturn(true);
        doThrow(new IllegalStateException("boom")).when(handler).execute();
        JobRunner runner = new JobRunner(lock, List.of(handler));

        assertDoesNotThrow(() -> runner.run(JobCatalog.get(JobKeys.SERVER_PROBE), "30"));
        verify(handler).execute();
    }

    @Test
    void skipsOverlappingRunUntilPreviousCompletes() throws Exception {
        ScheduledTaskLock lock = mock(ScheduledTaskLock.class);
        when(lock.tryAcquire(anyString(), any())).thenReturn(true);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        JobHandler handler = new JobHandler() {
            @Override
            public String jobKey() {
                return JobKeys.SERVER_PROBE;
            }

            @Override
            public void execute() {
                runs.incrementAndGet();
                entered.countDown();
                try {
                    release.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        JobRunner runner = new JobRunner(lock, List.of(handler));

        Thread first = new Thread(() -> runner.run(JobCatalog.get(JobKeys.SERVER_PROBE), "30"));
        first.start();
        assertTrue(entered.await(2, TimeUnit.SECONDS));

        runner.run(JobCatalog.get(JobKeys.SERVER_PROBE), "30");
        assertEquals(1, runs.get());
        verify(lock, times(1)).tryAcquire(anyString(), any());

        release.countDown();
        first.join(2000);
        runner.run(JobCatalog.get(JobKeys.SERVER_PROBE), "30");
        assertEquals(2, runs.get());
    }

    private JobHandler handler(String key) {
        JobHandler handler = mock(JobHandler.class);
        when(handler.jobKey()).thenReturn(key);
        return handler;
    }
}
