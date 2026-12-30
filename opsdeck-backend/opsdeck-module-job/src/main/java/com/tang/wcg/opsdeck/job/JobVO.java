package com.tang.wcg.opsdeck.job;

import java.time.LocalDateTime;

/**
 * 定时任务列表项。minSeconds/maxSeconds 仅 INTERVAL 任务有值，供前端校验输入范围。
 */
public record JobVO(
        Long id,
        String jobKey,
        String jobName,
        JobGroup jobGroup,
        ScheduleType scheduleType,
        String scheduleExpr,
        Boolean enabled,
        String description,
        Integer minSeconds,
        Integer maxSeconds,
        LocalDateTime nextFireTime
) {
}
