package com.tang.wcg.opsdeck.job;

import com.tang.wcg.opsdeck.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledJobServiceTest {

    @Test
    void updateScheduleRejectsOutOfRange() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        ScheduledJobEngine engine = mock(ScheduledJobEngine.class);
        when(mapper.selectById(3L)).thenReturn(row(3L, JobKeys.METRIC_COLLECT));
        ScheduledJobService service = new ScheduledJobService(mapper, engine);

        assertThrows(BizException.class, () -> service.updateSchedule(3L, "5"));
        verify(mapper, never()).updateById(any(ScheduledJob.class));
        verify(engine, never()).reload();
    }

    @Test
    void updateSchedulePersistsAndReloads() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        ScheduledJobEngine engine = mock(ScheduledJobEngine.class);
        when(mapper.selectById(3L)).thenReturn(row(3L, JobKeys.METRIC_COLLECT));
        ScheduledJobService service = new ScheduledJobService(mapper, engine);

        service.updateSchedule(3L, " 120 ");

        ArgumentCaptor<ScheduledJob> captor = ArgumentCaptor.forClass(ScheduledJob.class);
        verify(mapper).updateById(captor.capture());
        assertEquals("120", captor.getValue().getScheduleExpr());
        verify(engine).reload();
    }

    @Test
    void setEnabledUpdatesAndReloads() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        ScheduledJobEngine engine = mock(ScheduledJobEngine.class);
        ScheduledJob row = row(1L, JobKeys.SERVER_PROBE);
        when(mapper.selectById(1L)).thenReturn(row);
        ScheduledJobService service = new ScheduledJobService(mapper, engine);

        service.setEnabled(1L, false);

        ArgumentCaptor<ScheduledJob> captor = ArgumentCaptor.forClass(ScheduledJob.class);
        verify(mapper).updateById(captor.capture());
        assertFalse(captor.getValue().getEnabled());
        verify(engine).reload();
        assertThrows(BizException.class, () -> service.setEnabled(1L, null));
    }

    @Test
    void previewReturnsCronTimesAndRejectsInvalid() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        when(mapper.selectById(4L)).thenReturn(row(4L, JobKeys.METRIC_AGGREGATE));
        ScheduledJobService service = new ScheduledJobService(mapper, mock(ScheduledJobEngine.class));

        List<LocalDateTime> times = service.preview(4L, "0 5 * * * ?");
        assertEquals(3, times.size());
        assertThrows(BizException.class, () -> service.preview(4L, "* * * * * ?"));
    }

    @Test
    void listReturnsRangeAndNextFireTime() {
        ScheduledJobMapper mapper = mock(ScheduledJobMapper.class);
        ScheduledJobEngine engine = mock(ScheduledJobEngine.class);
        ScheduledJob row = row(1L, JobKeys.SERVER_PROBE);
        LocalDateTime next = LocalDateTime.of(2026, 12, 30, 10, 0);
        when(engine.jobs()).thenReturn(List.of(row));
        when(engine.nextFireTime(row)).thenReturn(next);
        ScheduledJobService service = new ScheduledJobService(mapper, engine);

        List<JobVO> result = service.list();

        assertEquals(1, result.size());
        assertEquals(10, result.get(0).minSeconds());
        assertEquals(600, result.get(0).maxSeconds());
        assertNotNull(result.get(0).nextFireTime());
        assertEquals(next, result.get(0).nextFireTime());
    }

    private ScheduledJob row(Long id, String key) {
        JobDefinition def = JobCatalog.get(key);
        ScheduledJob row = new ScheduledJob();
        row.setId(id);
        row.setJobKey(def.key());
        row.setJobName(def.name());
        row.setJobGroup(def.group());
        row.setScheduleType(def.type());
        row.setScheduleExpr(def.defaultExpr());
        row.setEnabled(true);
        row.setDescription(def.description());
        return row;
    }
}
