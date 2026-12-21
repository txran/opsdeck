package com.tang.wcg.opsdeck.web.system;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.system.auth.UserPrincipal;
import com.tang.wcg.opsdeck.system.user.User;
import com.tang.wcg.opsdeck.system.user.UserService;
import com.tang.wcg.opsdeck.system.auth.TokenService;
import com.tang.wcg.opsdeck.web.config.TokenCookieService;
import com.tang.wcg.opsdeck.web.config.RestAccessDeniedHandler;
import com.tang.wcg.opsdeck.web.config.RestAuthenticationEntryPoint;
import com.tang.wcg.opsdeck.web.config.SecurityConfig;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = com.tang.wcg.opsdeck.web.config.AuditLogFilter.class))
@AutoConfigureMockMvc
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class, SystemControllerSecurityTest.PropertiesConfig.class})
class SystemControllerSecurityTest {

    @TestConfiguration
    static class PropertiesConfig {
        @Bean
        OpsdeckProperties ompProperties() {
            return new OpsdeckProperties();
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockBean
    private UserService userService;

    @MockBean
    private TokenService tokenService;

    @MockBean
    private TokenCookieService tokenCookieService;


    @Test
    void normal_user_cannot_access_system_user_page() throws Exception {
        UserPrincipal principal = principal(false, Set.of("menu:server"));
        mvc.perform(get("/api/system/user/page").with(authentication(
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    void super_admin_can_access_system_user_page() throws Exception {
        when(userService.page(any(), anyInt(), anyInt())).thenReturn(new Page<User>());
        UserPrincipal principal = principal(true, Set.of("ROLE_SUPER_ADMIN"));
        mvc.perform(get("/api/system/user/page").with(authentication(
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private UserPrincipal principal(boolean superAdmin, Set<String> permissions) {
        return new UserPrincipal(1L, "tester", "测试用户", 1L, 1L, Set.of(1L),
                superAdmin, false, permissions);
    }
}