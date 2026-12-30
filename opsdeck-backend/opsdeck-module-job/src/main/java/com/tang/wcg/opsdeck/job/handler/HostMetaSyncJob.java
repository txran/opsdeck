package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.server.agent.HostMetaSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HostMetaSyncJob implements JobHandler {

    private final HostMetaSyncService hostMetaSyncService;

    @Override
    public String jobKey() {
        return JobKeys.HOST_META_SYNC;
    }

    @Override
    public void execute() {
        hostMetaSyncService.runRound();
    }
}
