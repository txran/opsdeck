package com.tang.wcg.opsdeck.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录鉴权拦截器（二期实现）。
 * <p>
 * 一期不做登录与权限，本类为空实现，开关 opsdeck.auth.enabled 默认关闭。
 * 二期接入后在此校验登录态并把操作人写入上下文，供各模块填充 operator_name。
 */
@Slf4j
public class AuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // TODO 二期：校验登录态，未登录则写出统一错误结构并返回 false
        return true;
    }
}
