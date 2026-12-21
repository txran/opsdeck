package com.tang.wcg.opsdeck.common.config;

import com.tang.wcg.opsdeck.common.web.TraceIdFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层通用配置：追踪号过滤器。
 * 登录鉴权由 opsdeck-web 的 Spring Security 过滤链负责，不再使用 MVC 拦截器。
 * 内网不配置跨域：前端与接口由 Nginx 保证同源。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter() {
        FilterRegistrationBean<TraceIdFilter> bean = new FilterRegistrationBean<>(new TraceIdFilter());
        bean.setOrder(Integer.MIN_VALUE + 100);
        bean.addUrlPatterns("/*");
        return bean;
    }
}