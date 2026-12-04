package com.tang.wcg.omp.common.config;

import com.tang.wcg.omp.common.web.AuthInterceptor;
import com.tang.wcg.omp.common.web.TraceIdFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层通用配置：追踪号过滤器、鉴权拦截器（默认关闭）。
 * 一期内网不配置跨域：前端与接口由 Nginx 保证同源。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final OmpProperties properties;

    public WebMvcConfig(OmpProperties properties) {
        this.properties = properties;
    }

    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter() {
        FilterRegistrationBean<TraceIdFilter> bean = new FilterRegistrationBean<>(new TraceIdFilter());
        bean.setOrder(Integer.MIN_VALUE + 100);
        bean.addUrlPatterns("/*");
        return bean;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (properties.getAuth().isEnabled()) {
            registry.addInterceptor(new AuthInterceptor())
                    .addPathPatterns("/api/**")
                    .excludePathPatterns("/api/agent/**");
        }
    }
}
