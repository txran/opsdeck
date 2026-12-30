package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.server.metric.MetricService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MetricCleanupHourlyJob implements JobHandler {

    private final MetricService metricService;

    @Override
    public String jobKey() {
        return JobKeys.METRIC_CLEANUP_HOURLY;
    }

    @Override
    public void execute() {
        metricService.cleanupHourly();
    }
}
