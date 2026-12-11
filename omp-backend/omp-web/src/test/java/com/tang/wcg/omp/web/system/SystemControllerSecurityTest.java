package com.tang.wcg.omp.web.system;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.system.user.User;
import com.tang.wcg.omp.system.user.UserService;
import com.tang.wcg.omp.web.config.RestAccessDeniedHandler;
import com.tang.wcg.omp.web.config.RestAuthenticationEntryPoint;
import com.tang.wcg.omp.web.config.SecurityConfig;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class,
        excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = com.tang.wcg.omp.web.config.AuditLogFilter.class))
@AutoConfigureMockMvc
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class, SystemControllerSecurityTest.PropertiesConfig.class})
class SystemControllerSecurityTest {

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
    private UserService userService;

    @MockBean
    private FindByIndexNameSessionRepository<?> sessionRepository;


    @Test
    @WithMockUser(authorities = "menu:server")
    void normal_user_cannot_access_system_user_page() throws Exception {
        mvc.perform(get("/api/system/user/page"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    @WithMockUser(authorities = "ROLE_SUPER_ADMIN")
    void super_admin_can_access_system_user_page() throws Exception {
        when(userService.page(any(), anyInt(), anyInt())).thenReturn(new Page<User>());

        mvc.perform(get("/api/system/user/page"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }
}