package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.server.metric.MetricService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Component
@RequiredArgsConstructor
public class MetricAggregateJob implements JobHandler {

    private final MetricService metricService;

    @Override
    public String jobKey() {
        return JobKeys.METRIC_AGGREGATE;
    }

    @Override
    public void execute() {
        LocalDateTime lastHour = LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.HOURS);
        metricService.aggregateHour(lastHour);
    }
}
