package com.tang.wcg.opsdeck.job.handler;

import com.tang.wcg.opsdeck.job.JobHandler;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.system.audit.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuditCleanupJob implements JobHandler {

    private final AuditLogService auditLogService;

    @Override
    public String jobKey() {
        return JobKeys.AUDIT_CLEANUP;
    }

    @Override
    public void execute() {
        auditLogService.cleanupExpired();
    }
}
