package com.tang.wcg.opsdeck.web.config;

import com.tang.wcg.opsdeck.system.auth.Pbkdf2Sm3PasswordEncoder;
import com.tang.wcg.opsdeck.system.auth.UserPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;

/**
 * 权限管理安全配置：Redis 长短令牌 + HttpOnly Cookie，无状态；接口默认登录，白名单放行。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new Pbkdf2Sm3PasswordEncoder();
    }

    @Bean
    @ConditionalOnBean(AuditLogFilter.class)
    public FilterRegistrationBean<AuditLogFilter> auditLogFilterRegistration(AuditLogFilter filter) {
        FilterRegistrationBean<AuditLogFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @ConditionalOnBean(TokenAuthenticationFilter.class)
    public FilterRegistrationBean<TokenAuthenticationFilter> tokenAuthenticationFilterRegistration(
            TokenAuthenticationFilter filter) {
        FilterRegistrationBean<TokenAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * 登录由 AuthService 手工校验，不使用 Spring Security 的表单登录。
     * 声明空的 UserDetailsService，避免 Spring Boot 生成默认账号与随机密码。
     */
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler,
            TokenAuthenticationFilter tokenAuthenticationFilter,
            ObjectProvider<AuditLogFilter> auditLogFilterProvider) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/auth/login",
                                "/api/auth/logout",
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
                                    || uri.equals("/api/auth/me")
                                    || uri.equals("/api/auth/selectScope")
                                    || uri.equals("/api/auth/scopes");
                            return new AuthorizationDecision(allowed);
                        }));
        http.addFilterAfter(tokenAuthenticationFilter, SecurityContextHolderFilter.class);
        AuditLogFilter auditLogFilter = auditLogFilterProvider.getIfAvailable();
        if (auditLogFilter != null) {
            http.addFilterAfter(auditLogFilter, TokenAuthenticationFilter.class);
        }
        return http.build();
    }
}
