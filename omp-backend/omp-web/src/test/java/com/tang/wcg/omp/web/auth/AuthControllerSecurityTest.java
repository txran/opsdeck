package com.tang.wcg.omp.web.auth;

import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.system.auth.AuthService;
import com.tang.wcg.omp.system.auth.LoginResult;
import com.tang.wcg.omp.system.auth.UserPrincipal;
import com.tang.wcg.omp.web.config.RestAccessDeniedHandler;
import com.tang.wcg.omp.web.config.RestAuthenticationEntryPoint;
import com.tang.wcg.omp.web.config.SecurityConfig;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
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
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AuthController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = com.tang.wcg.omp.web.config.AuditLogFilter.class))
@AutoConfigureMockMvc
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class, AuthControllerSecurityTest.PropertiesConfig.class})
class AuthControllerSecurityTest {

    @TestConfiguration
    static class PropertiesConfig {
        @Bean
        OmpProperties ompProperties() {
            return new OmpProperties();
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockBean
    private AuthService authService;

    @MockBean
    private FindByIndexNameSessionRepository<?> sessionRepository;

    @MockBean
    private SessionAuthenticationStrategy sessionAuthenticationStrategy;


    @Test
    void unauthenticated_request_returns_401_json() throws Exception {
        mvc.perform(get("/api/server/page"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void login_is_permit_all() throws Exception {
        when(authService.login(any(), any()))
                .thenReturn(new LoginResult(true, "token", List.of(), null, null));

        mvc.perform(post("/api/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"username":"admin","passwordCipher":"cipher","timestamp":1,"nonce":"n"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void login_with_single_scope_runs_session_authentication_strategy() throws Exception {
        UserPrincipal principal = principal();
        when(authService.login(any(), any()))
                .thenReturn(new LoginResult(false, null, List.of(), principal, null));

        mvc.perform(post("/api/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"username":"admin","passwordCipher":"cipher","timestamp":1,"nonce":"n"}
                                """))
                .andExpect(status().isOk());

        verify(sessionAuthenticationStrategy).onAuthentication(any(), any(), any());
    }

    @Test
    void switch_scope_keeps_current_session_without_new_login_strategy() throws Exception {
        UserPrincipal principal = principal();
        when(authService.switchScope(any(), any(), any())).thenReturn(principal);

        mvc.perform(post("/api/auth/switchScope")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities())))
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"departmentId":1,"environmentId":1}
                                """))
                .andExpect(status().isOk());

        verify(sessionAuthenticationStrategy, never()).onAuthentication(any(), any(), any());
    }

    @Test
    void absolute_timeout_rejects_existing_session() throws Exception {
        UserPrincipal principal = principal();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SecurityConfig.LOGIN_AT_ATTRIBUTE,
                System.currentTimeMillis() - Duration.ofHours(13).toMillis());

        mvc.perform(get("/api/auth/me")
                        .session(session)
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities()))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    private UserPrincipal principal() {
        return new UserPrincipal(1L, "admin", "管理员", 1L, 1L, Set.of(1L),
                true, false, Set.of("ROLE_SUPER_ADMIN"));
    }
}