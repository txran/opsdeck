package com.tang.wcg.opsdeck.web.auth;

import com.tang.wcg.opsdeck.system.auth.AuthService;
import com.tang.wcg.opsdeck.system.auth.LoginResult;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AuthController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                classes = com.tang.wcg.opsdeck.web.config.AuditLogFilter.class))
@AutoConfigureMockMvc
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class, TokenCookieService.class})
class AuthControllerSecurityTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private AuthService authService;

    @MockBean
    private TokenService tokenService;

    @MockBean
    private UserService userService;

    @Test
    void unauthenticated_request_returns_401_json() throws Exception {
        mvc.perform(get("/api/server/page"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void login_is_permit_all() throws Exception {
        when(authService.login(any(), any()))
                .thenReturn(new LoginResult(true, List.of(), false, null, 1L, null));

        mvc.perform(post("/api/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"username":"admin","passwordCipher":"cipher","timestamp":1,"nonce":"n"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        verify(tokenService).issueLong(1L);
    }

    @Test
    void login_with_single_scope_issues_long_and_short_tokens() throws Exception {
        UserPrincipal principal = principal();
        when(authService.login(any(), any()))
                .thenReturn(new LoginResult(false, List.of(), true, principal, 1L, null));
        when(tokenService.issueLong(1L)).thenReturn("long-token");
        when(tokenService.issueShort(principal)).thenReturn("short-token");

        mvc.perform(post("/api/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"username":"admin","passwordCipher":"cipher","timestamp":1,"nonce":"n"}
                                """))
                .andExpect(status().isOk());

        verify(tokenService).issueLong(1L);
        verify(tokenService).issueShort(principal);
    }

    @Test
    void switch_scope_replaces_short_token() throws Exception {
        UserPrincipal principal = principal();
        when(tokenService.validateLong(nullable(String.class))).thenReturn(null);
        when(authService.switchScope(1L, 1L, 1L)).thenReturn(principal);
        when(tokenService.issueShort(principal)).thenReturn("new-short");

        mvc.perform(post("/api/auth/switchScope")
                        .with(authentication(new UsernamePasswordAuthenticationToken(
                                principal, null, principal.getAuthorities())))
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"departmentId":1,"environmentId":1}
                                """))
                .andExpect(status().isOk());

        verify(tokenService).issueShort(principal);
    }

    private UserPrincipal principal() {
        return new UserPrincipal(1L, "admin", "管理员", 1L, 1L, Set.of(1L),
                true, false, Set.of("ROLE_SUPER_ADMIN"));
    }
}
