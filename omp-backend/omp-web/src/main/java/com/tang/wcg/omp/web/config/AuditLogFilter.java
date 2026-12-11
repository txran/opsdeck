package com.tang.wcg.omp.web.config;

import com.tang.wcg.omp.common.exception.TraceIds;
import com.tang.wcg.omp.system.audit.AuditLog;
import com.tang.wcg.omp.system.audit.AuditLogService;
import com.tang.wcg.omp.system.audit.SensitiveDataMasker;
import com.tang.wcg.omp.system.auth.UserPrincipal;
import com.tang.wcg.omp.system.dept.Department;
import com.tang.wcg.omp.system.dept.DepartmentService;
import com.tang.wcg.omp.system.env.Environment;
import com.tang.wcg.omp.system.env.EnvironmentService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * 操作台账过滤器：请求结束后组装一条台账，交给异步队列落库。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogFilter extends OncePerRequestFilter {

    private final AuditLogService auditLogService;
    private final SensitiveDataMasker masker;
    private final DepartmentService departmentService;
    private final EnvironmentService environmentService;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri.startsWith("/actuator/")
                || uri.startsWith("/api/agent/")
                || uri.equals("/api/system/ping");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long start = System.currentTimeMillis();
        LocalDateTime requestTime = LocalDateTime.now();
        ContentCachingRequestWrapper wrapped = new ContentCachingRequestWrapper(request);
        try {
            filterChain.doFilter(wrapped, response);
        } finally {
            try {
                auditLogService.record(build(wrapped, response, start, requestTime));
            } catch (Exception e) {
                log.warn("组装操作台账失败 uri={}：{}", request.getRequestURI(), e.getMessage());
            }
        }
    }

    private AuditLog build(ContentCachingRequestWrapper request, HttpServletResponse response,
                           long start, LocalDateTime requestTime) {
        AuditLog entry = new AuditLog();
        entry.setTraceId(TraceIds.current());
        entry.setRequestMethod(request.getMethod());
        entry.setRequestUri(request.getRequestURI());
        entry.setQueryString(masker.maskQuery(request.getQueryString()));
        entry.setRequestBody(readBody(request));
        entry.setHttpStatus(response.getStatus());
        entry.setDurationMs(Math.max(0, System.currentTimeMillis() - start));
        entry.setClientIp(clientIp(request));
        entry.setUserAgent(truncate(request.getHeader("User-Agent"), 500));
        entry.setRequestTime(requestTime);

        Object businessCode = request.getAttribute("audit.businessCode");
        if (businessCode instanceof Integer code) {
            entry.setBusinessCode(code);
            entry.setSuccess(response.getStatus() < 400 && code == 0);
        } else {
            entry.setSuccess(response.getStatus() < 400);
        }
        Object error = request.getAttribute("audit.error");
        if (error instanceof String message) {
            entry.setErrorMsg(truncate(message, 1000));
        }

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            entry.setUserId(principal.getUserId());
            entry.setUsername(principal.getUsername());
            entry.setDepartmentId(principal.getDepartmentId());
            entry.setEnvironmentId(principal.getEnvironmentId());
            entry.setDepartmentName(nameOfDepartment(principal.getDepartmentId()));
            entry.setEnvironmentName(nameOfEnvironment(principal.getEnvironmentId()));
        } else {
            Object auditUsername = request.getAttribute("audit.username");
            if (auditUsername instanceof String username) {
                entry.setUsername(username);
            }
        }
        return entry;
    }

    private String readBody(ContentCachingRequestWrapper request) {
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase().contains("multipart/")) {
            return "[multipart]";
        }
        byte[] bytes = request.getContentAsByteArray();
        if (bytes.length == 0) {
            return null;
        }
        return masker.mask(new String(bytes, StandardCharsets.UTF_8));
    }

    private String nameOfDepartment(Long id) {
        if (id == null) {
            return null;
        }
        try {
            Department dept = departmentService.getByIdOrThrow(id);
            return dept.getDeptName();
        } catch (Exception e) {
            return null;
        }
    }

    private String nameOfEnvironment(Long id) {
        if (id == null) {
            return null;
        }
        try {
            Environment env = environmentService.getByIdOrThrow(id);
            return env.getEnvName();
        } catch (Exception e) {
            return null;
        }
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}