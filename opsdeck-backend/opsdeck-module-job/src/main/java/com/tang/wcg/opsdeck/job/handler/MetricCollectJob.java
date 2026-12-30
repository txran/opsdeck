package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.server.metric.ServerCollectService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MetricCollectJob implements JobHandler {

    private final ServerCollectService serverCollectService;

    @Override
    public String jobKey() {
        return JobKeys.METRIC_COLLECT;
    }

    @Override
    public void execute() {
        serverCollectService.collectRound();
    }
}
