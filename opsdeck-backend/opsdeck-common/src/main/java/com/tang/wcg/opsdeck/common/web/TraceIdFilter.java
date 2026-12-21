package com.tang.wcg.opsdeck.common.web;

import com.tang.wcg.opsdeck.common.exception.TraceIds;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * 每个请求生成追踪号：写入日志上下文与响应头，便于按追踪号查日志。
 * 通过 WebMvcConfig 以 FilterRegistrationBean 方式注册，本类不加 @Component，避免重复注册。
 */
@Slf4j
public class TraceIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(TraceIds.HEADER);
        String traceId = (incoming == null || incoming.isBlank() || incoming.length() > 64)
                ? newTraceId()
                : incoming.trim();
        MDC.put(TraceIds.MDC_KEY, traceId);
        response.setHeader(TraceIds.HEADER, traceId);
        long start = System.currentTimeMillis();
        try {
            chain.doFilter(request, response);
        } finally {
            long cost = System.currentTimeMillis() - start;
            // 业务 code 在响应体里，Filter 层拿不到；这里记录 HTTP 状态，uri 固定可 grep
            log.info("[API] {} {} {}ms code={}", request.getMethod(), request.getRequestURI(),
                    cost, response.getStatus());
            MDC.remove(TraceIds.MDC_KEY);
        }
    }

    private static String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
