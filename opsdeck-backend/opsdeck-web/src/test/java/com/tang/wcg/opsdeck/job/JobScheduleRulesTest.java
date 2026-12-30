package com.tang.wcg.opsdeck.job;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class JobScheduleRulesTest {

    @Test
    void intervalBoundaries() {
        JobDefinition probe = JobCatalog.get(JobKeys.SERVER_PROBE);
        assertNull(JobScheduleRules.validate(probe, "10"));
        assertNull(JobScheduleRules.validate(probe, "600"));
        assertEquals("服务器探活间隔必须在 10~600 秒之间",
                JobScheduleRules.validate(probe, "9"));
        assertEquals("服务器探活间隔必须是整数秒",
                JobScheduleRules.validate(probe, "abc"));
    }

    @Test
    void cronValidAndFrequent() {
        JobDefinition audit = JobCatalog.get(JobKeys.AUDIT_CLEANUP);
        assertNull(JobScheduleRules.validate(audit, "0 30 2 * * ?"));
        assertEquals("CRON 相邻两次触发间隔不能小于 60 秒",
                JobScheduleRules.validate(audit, "* * * * * ?"));
        assertEquals("CRON 表达式格式不正确",
                JobScheduleRules.validate(audit, "not-a-cron"));
    }

    @Test
    void previewReturnsNextThreeTimes() {
        List<LocalDateTime> times = JobScheduleRules.preview(
                JobCatalog.get(JobKeys.METRIC_AGGREGATE), "0 5 * * * ?",
                LocalDateTime.of(2026, 12, 30, 3, 0, 0));
        assertEquals(List.of(
                LocalDateTime.of(2026, 12, 30, 3, 5),
                LocalDateTime.of(2026, 12, 30, 4, 5),
                LocalDateTime.of(2026, 12, 30, 5, 5)), times);
    }

    @Test
    void effectiveExprFallsBackToDefault() {
        JobDefinition collect = JobCatalog.get(JobKeys.METRIC_COLLECT);
        assertEquals("60", JobScheduleRules.effectiveExpr(collect, "oops"));
        assertEquals("120", JobScheduleRules.effectiveExpr(collect, " 120 "));
    }
}
