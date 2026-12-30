package com.tang.wcg.opsdeck.web.system;

import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.job.JobVO;
import com.tang.wcg.opsdeck.job.ScheduledJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务管理，仅超级管理员可访问（ADR-019）。
 */
@RestController
@RequestMapping("/api/system/job")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class ScheduledJobController {

    private final ScheduledJobService scheduledJobService;

    @GetMapping("/list")
    public Result<List<JobVO>> list() {
        return Result.ok(scheduledJobService.list());
    }

    @PostMapping("/setEnabled")
    public Result<Void> setEnabled(@RequestBody EnableRequest request) {
        scheduledJobService.setEnabled(request == null ? null : request.id(),
                request == null ? null : request.enabled());
        return Result.ok();
    }

    @PostMapping("/updateSchedule")
    public Result<Void> updateSchedule(@RequestBody ScheduleRequest request) {
        scheduledJobService.updateSchedule(request == null ? null : request.id(),
                request == null ? null : request.scheduleExpr());
        return Result.ok();
    }

    @PostMapping("/preview")
    public Result<List<LocalDateTime>> preview(@RequestBody ScheduleRequest request) {
        return Result.ok(scheduledJobService.preview(request == null ? null : request.id(),
                request == null ? null : request.scheduleExpr()));
    }

    public record EnableRequest(Long id, Boolean enabled) {
    }

    public record ScheduleRequest(Long id, String scheduleExpr) {
    }
}
