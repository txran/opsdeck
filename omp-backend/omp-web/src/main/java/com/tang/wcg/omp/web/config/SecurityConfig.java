package com.tang.wcg.omp.web.config;

import com.tang.wcg.omp.system.auth.Pbkdf2Sm3PasswordEncoder;
import com.tang.wcg.omp.system.auth.UserPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.security.SpringSessionBackedSessionRegistry;

/**
 * 权限管理安全配置：Redis Session + Cookie，接口默认登录，白名单放行。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${omp.auth.session.max-sessions:3}")
    private int maxSessions;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Pbkdf2Sm3PasswordEncoder();
    }

    /** 台账过滤器只挂在 Security 过滤链里，禁止 Servlet 容器再自动注册一次 */
    @Bean
    @ConditionalOnBean(AuditLogFilter.class)
    public FilterRegistrationBean<AuditLogFilter> auditLogFilterRegistration(AuditLogFilter filter) {
        FilterRegistrationBean<AuditLogFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * 登录由 AuthService 手工校验，不使用 Spring Security 的表单登录。
     * 声明一个空的 UserDetailsService，避免 Spring Boot 生成默认账号与随机密码。
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Bean
    public SpringSessionBackedSessionRegistry<?> sessionRegistry(
            FindByIndexNameSessionRepository repository) {
        return new SpringSessionBackedSessionRegistry(repository);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler,
            SpringSessionBackedSessionRegistry<?> sessionRegistry,
            ObjectProvider<AuditLogFilter> auditLogFilterProvider) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .maximumSessions(maxSessions)
                        .maxSessionsPreventsLogin(false)
                        .sessionRegistry(sessionRegistry))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/auth/login",
                                "/api/auth/selectScope",
                                "/api/system/crypto",
                                "/api/agent/**",
                                "/actuator/health",
                                "/error"
                        ).permitAll()
                        .anyRequest().access((authentication, context) -> {
                            Authentication current = authentication.get();
                            if (current == null || !(current.getPrincipal() instanceof UserPrincipal principal)) {
                                return new AuthorizationDecision(false);
                            }
                            if (!principal.isMustChangePassword()) {
                                return new AuthorizationDecision(true);
                            }
                            String uri = context.getRequest().getRequestURI();
                            boolean allowed = uri.equals("/api/auth/changePassword")
                                    || uri.equals("/api/auth/logout")
                                    || uri.equals("/api/auth/me");
                            return new AuthorizationDecision(allowed);
                        }));
        AuditLogFilter auditLogFilter = auditLogFilterProvider.getIfAvailable();
        if (auditLogFilter != null) {
            http.addFilterAfter(auditLogFilter, SecurityContextHolderFilter.class);
        }
        return http.build();
    }
}