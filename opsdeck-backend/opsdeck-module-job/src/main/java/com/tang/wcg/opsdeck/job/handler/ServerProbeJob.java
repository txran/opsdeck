package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.server.agent.AgentHealthProbe;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ServerProbeJob implements JobHandler {

    private final AgentHealthProbe agentHealthProbe;

    @Override
    public String jobKey() {
        return JobKeys.SERVER_PROBE;
    }

    @Override
    public void execute() {
        agentHealthProbe.runRound();
    }
}
