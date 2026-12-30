package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.application.instance.InstanceStatusInspector;
import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InstanceStatusJob implements JobHandler {

    private final InstanceStatusInspector instanceStatusInspector;

    @Override
    public String jobKey() {
        return JobKeys.INSTANCE_STATUS;
    }

    @Override
    public void execute() {
        instanceStatusInspector.runRound();
    }
}
