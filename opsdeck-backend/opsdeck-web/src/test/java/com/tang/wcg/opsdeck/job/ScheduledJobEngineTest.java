package com.tang.wcg.opsdeck.job;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledJobEngineTest {

    @Test
    void startupFailsWhenPresetJobMissing() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        List<ScheduledJob> rows = allRows();
        rows.remove(0);
        when(mapper.selectList(any())).thenReturn(rows);
        ScheduledJobEngine engine = new ScheduledJobEngine(mapper, mock(JobRunner.class), mock(TaskScheduler.class));

        IllegalStateException ex = assertThrows(IllegalStateException.class, engine::reload);
        assertTrue(ex.getMessage().contains(JobKeys.SERVER_PROBE));
    }

    @Test
    void disabledJobIsNotScheduled() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        List<ScheduledJob> rows = allRows();
        rows.get(0).setEnabled(false);
        when(mapper.selectList(any())).thenReturn(rows);
        TaskScheduler scheduler = mock(TaskScheduler.class);
        when(scheduler.schedule(any(Runnable.class), any(Trigger.class))).thenAnswer(inv -> mock(ScheduledFuture.class));
        when(scheduler.scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenAnswer(inv -> mock(ScheduledFuture.class));
        ScheduledJobEngine engine = new ScheduledJobEngine(mapper, mock(JobRunner.class), scheduler);

        engine.reload();

        verify(scheduler, times(2)).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
        verify(scheduler, never()).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void reloadReschedulesOnlyChangedJob() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        List<ScheduledJob> rows = allRows();
        when(mapper.selectList(any())).thenReturn(rows);
        TaskScheduler scheduler = mock(TaskScheduler.class);
        List<ScheduledFuture<?>> futures = new ArrayList<>();
        when(scheduler.schedule(any(Runnable.class), any(Trigger.class))).thenAnswer(inv -> {
            ScheduledFuture<?> future = mock(ScheduledFuture.class);
            futures.add(future);
            return future;
        });
        when(scheduler.scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenAnswer(inv -> {
                    ScheduledFuture<?> future = mock(ScheduledFuture.class);
                    futures.add(future);
                    return future;
                });
        ScheduledJobEngine engine = new ScheduledJobEngine(mapper, mock(JobRunner.class), scheduler);

        engine.reload();
        // 首次按目录顺序排程：probe、host-meta、collect、aggregate、cleanup-raw、cleanup-hourly、instance、audit
        ScheduledFuture<?> collectFuture = futures.get(2);
        ScheduledJob collect = rows.stream().filter(r -> r.getJobKey().equals(JobKeys.METRIC_COLLECT)).findFirst().orElseThrow();
        collect.setScheduleExpr("120");
        engine.reload();

        verify(collectFuture).cancel(false);
        verify(futures.get(0), never()).cancel(false);
        verify(scheduler, times(4)).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
    }

    @Test
    void invalidStoredExprFallsBackToDefault() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        List<ScheduledJob> rows = allRows();
        rows.stream().filter(r -> r.getJobKey().equals(JobKeys.METRIC_COLLECT))
                .findFirst().orElseThrow().setScheduleExpr("oops");
        when(mapper.selectList(any())).thenReturn(rows);
        TaskScheduler scheduler = mock(TaskScheduler.class);
        when(scheduler.schedule(any(Runnable.class), any(Trigger.class))).thenAnswer(inv -> mock(ScheduledFuture.class));
        when(scheduler.scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class)))
                .thenAnswer(inv -> mock(ScheduledFuture.class));
        ScheduledJobEngine engine = new ScheduledJobEngine(mapper, mock(JobRunner.class), scheduler);

        engine.reload();

        ScheduledJob collect = engine.jobs().stream()
                .filter(r -> r.getJobKey().equals(JobKeys.METRIC_COLLECT)).findFirst().orElseThrow();
        assertEquals("60", collect.getScheduleExpr());
    }

    @Test
    void nextFireTimeIsNullWhenDisabledAndFutureWhenCronEnabled() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        TaskScheduler scheduler = mock(TaskScheduler.class);
        ScheduledJobEngine engine = new ScheduledJobEngine(mapper, mock(JobRunner.class), scheduler);

        ScheduledJob disabled = allRows().get(0);
        disabled.setEnabled(false);
        assertNull(engine.nextFireTime(disabled));

        ScheduledJob cron = allRows().stream()
                .filter(r -> r.getJobKey().equals(JobKeys.AUDIT_CLEANUP)).findFirst().orElseThrow();
        assertNotNull(engine.nextFireTime(cron));
    }

    private List<ScheduledJob> allRows() {
        List<ScheduledJob> rows = new ArrayList<>();
        long id = 1;
        for (JobDefinition def : JobCatalog.all()) {
            ScheduledJob row = new ScheduledJob();
            row.setId(id++);
            row.setJobKey(def.key());
            row.setJobName(def.name());
            row.setJobGroup(def.group());
            row.setScheduleType(def.type());
            row.setScheduleExpr(def.defaultExpr());
            row.setEnabled(true);
            row.setDescription(def.description());
            rows.add(row);
        }
        return rows;
    }
}
