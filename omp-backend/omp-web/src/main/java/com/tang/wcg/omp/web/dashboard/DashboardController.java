package com.tang.wcg.omp.web.dashboard;

import com.tang.wcg.omp.application.dashboard.DashboardService;
import com.tang.wcg.omp.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 看板接口（技术设计 8.4）。
 */
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/summary")
    public Result<DashboardService.DashboardSummary> summary() {
        return Result.ok(dashboardService.summary());
    }
}
