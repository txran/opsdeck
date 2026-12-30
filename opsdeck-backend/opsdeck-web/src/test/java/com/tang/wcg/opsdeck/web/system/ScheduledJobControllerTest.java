package com.tang.wcg.opsdeck.web.system;

import com.tang.wcg.opsdeck.common.config.JacksonConfig;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.job.JobGroup;
import com.tang.wcg.opsdeck.job.JobKeys;
import com.tang.wcg.opsdeck.job.JobVO;
import com.tang.wcg.opsdeck.job.ScheduleType;
import com.tang.wcg.opsdeck.job.ScheduledJobService;
import com.tang.wcg.opsdeck.system.auth.TokenService;
import com.tang.wcg.opsdeck.system.auth.UserPrincipal;
import com.tang.wcg.opsdeck.system.user.UserService;
import com.tang.wcg.opsdeck.web.config.RestAccessDeniedHandler;
import com.tang.wcg.opsdeck.web.config.RestAuthenticationEntryPoint;
import com.tang.wcg.opsdeck.web.config.SecurityConfig;
import com.tang.wcg.opsdeck.web.config.TokenCookieService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ScheduledJobController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                classes = com.tang.wcg.opsdeck.web.config.AuditLogFilter.class))
@AutoConfigureMockMvc
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class,
        JacksonConfig.class, ScheduledJobControllerTest.PropertiesConfig.class})
class ScheduledJobControllerTest {

    @TestConfiguration
    static class PropertiesConfig {
        @Bean
        OpsdeckProperties opsdeckProperties() {
            return new OpsdeckProperties();
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ScheduledJobService scheduledJobService;

    @MockBean
    private TokenService tokenService;

    @MockBean
    private TokenCookieService tokenCookieService;

    @MockBean
    private UserService userService;

    @Test
    void normalUserCannotListJobs() throws Exception {
        UserPrincipal principal = principal(false, Set.of("menu:server"));
        mvc.perform(get("/api/system/job/list").with(authentication(
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    void superAdminCanListJobsWithStringId() throws Exception {
        when(scheduledJobService.list()).thenReturn(List.of(new JobVO(
                1L, JobKeys.SERVER_PROBE, "服务器探活", JobGroup.SERVER, ScheduleType.INTERVAL,
                "30", true, "说明", 10, 600, LocalDateTime.of(2026, 12, 30, 10, 0))));
        UserPrincipal principal = principal(true, Set.of("ROLE_SUPER_ADMIN"));

        mvc.perform(get("/api/system/job/list").with(authentication(
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].id").value("1"))
                .andExpect(jsonPath("$.data[0].jobKey").value("server-probe"));
    }

    @Test
    void superAdminCanToggleJob() throws Exception {
        UserPrincipal principal = principal(true, Set.of("ROLE_SUPER_ADMIN"));
        mvc.perform(post("/api/system/job/setEnabled")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"1\",\"enabled\":false}")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(scheduledJobService).setEnabled(1L, false);
    }

    @Test
    void superAdminCanUpdateSchedule() throws Exception {
        UserPrincipal principal = principal(true, Set.of("ROLE_SUPER_ADMIN"));
        mvc.perform(post("/api/system/job/updateSchedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"3\",\"scheduleExpr\":\"120\"}")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(scheduledJobService).updateSchedule(3L, "120");
    }

    private UserPrincipal principal(boolean superAdmin, Set<String> permissions) {
        return new UserPrincipal(1L, "tester", "测试用户", 1L, 1L, Set.of(1L),
                superAdmin, false, permissions);
    }
}
