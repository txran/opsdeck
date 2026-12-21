package com.tang.wcg.opsdeck.web.config;

import com.tang.wcg.opsdeck.system.audit.AuditLogService;
import com.tang.wcg.opsdeck.system.audit.SensitiveDataMasker;
import com.tang.wcg.opsdeck.system.dept.DepartmentService;
import com.tang.wcg.opsdeck.system.env.EnvironmentService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AuditLogFilterTest {

    private final AuditLogFilter filter = new AuditLogFilter(
            mock(AuditLogService.class), mock(SensitiveDataMasker.class),
            mock(DepartmentService.class), mock(EnvironmentService.class));

    @Test
    void skips_agent_ping_and_actuator() {
        assertTrue(filter.shouldNotFilter(request("/api/agent/v1/register")));
        assertTrue(filter.shouldNotFilter(request("/api/system/ping")));
        assertTrue(filter.shouldNotFilter(request("/actuator/health")));
    }

    @Test
    void audits_business_requests() {
        assertFalse(filter.shouldNotFilter(request("/api/server/page")));
    }

    private MockHttpServletRequest request(String uri) {
        return new MockHttpServletRequest("GET", uri);
    }
}