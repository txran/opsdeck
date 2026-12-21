package com.tang.wcg.opsdeck.web.config;

import com.tang.wcg.opsdeck.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 把统一返回体的 code 写入 request attribute，供 AuditLogFilter 读取。
 */
@RestControllerAdvice
public class AuditCodeAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class selectedConverterType, ServerHttpRequest request,
                                  ServerHttpResponse response) {
        if (body instanceof Result<?> result && request instanceof ServletServerHttpRequest servletRequest) {
            HttpServletRequest httpRequest = servletRequest.getServletRequest();
            httpRequest.setAttribute("audit.businessCode", result.getCode());
            if (result.getCode() != 0) {
                httpRequest.setAttribute("audit.error", result.getMessage());
            }
        }
        return body;
    }
}