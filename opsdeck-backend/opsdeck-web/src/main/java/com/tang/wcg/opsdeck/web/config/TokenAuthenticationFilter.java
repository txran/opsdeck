package com.tang.wcg.opsdeck.web.config;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.auth.TokenService;
import com.tang.wcg.opsdeck.system.auth.UserPrincipal;
import com.tang.wcg.opsdeck.system.user.User;
import com.tang.wcg.opsdeck.system.user.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * 长短令牌认证过滤器。
 * <ul>
 *   <li>登录第二步/切换范围/scopes：只认长令牌；</li>
 *   <li>部门/环境管理、退出：优先短令牌，其次长令牌（登录页超管可用长令牌管理部门/环境）；</li>
 *   <li>其余接口：只认短令牌。</li>
 * </ul>
 * 令牌校验成功即续期 Redis TTL，并刷新 Cookie 的 Max-Age。
 */
@Component
@RequiredArgsConstructor
public class TokenAuthenticationFilter extends OncePerRequestFilter {

    private final TokenService tokenService;
    private final TokenCookieService cookieService;
    private final UserService userService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (!uri.startsWith("/api/") || uri.startsWith("/api/agent/")
                || uri.equals("/api/auth/login") || uri.equals("/api/system/crypto")) {
            filterChain.doFilter(request, response);
            return;
        }
        UserPrincipal principal = null;
        if (isLongOnlyPath(uri)) {
            principal = authenticateLong(cookieService.readLong(request), response);
        } else if (isLongOrShortPath(uri)) {
            principal = authenticateShort(cookieService.readShort(request), response);
            if (principal == null) {
                principal = authenticateLong(cookieService.readLong(request), response);
            }
        } else {
            principal = authenticateShort(cookieService.readShort(request), response);
        }
        if (principal != null) {
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        filterChain.doFilter(request, response);
    }

    private UserPrincipal authenticateLong(String token, HttpServletResponse response) {
        Long userId = tokenService.validateLong(token);
        if (userId == null) {
            return null;
        }
        User user;
        try {
            user = userService.getByIdOrThrow(userId);
        } catch (BizException e) {
            return null;
        }
        if (user.getStatus() != EnabledStatus.ENABLED) {
            return null;
        }
        boolean superAdmin = userService.hasSuperAdminRole(userId);
        cookieService.writeLong(response, token);
        Set<String> permissions = superAdmin ? Set.of("ROLE_SUPER_ADMIN") : Set.of();
        return new UserPrincipal(userId, user.getUsername(), user.getDisplayName(),
                null, null, Set.of(), superAdmin,
                Boolean.TRUE.equals(user.getMustChangePassword()), permissions);
    }

    private UserPrincipal authenticateShort(String token, HttpServletResponse response) {
        UserPrincipal principal = tokenService.validateShort(token);
        if (principal != null) {
            cookieService.writeShort(response, token);
        }
        return principal;
    }

    private boolean isLongOnlyPath(String uri) {
        return uri.equals("/api/auth/selectScope")
                || uri.equals("/api/auth/switchScope")
                || uri.equals("/api/auth/scopes");
    }

    private boolean isLongOrShortPath(String uri) {
        return uri.equals("/api/auth/logout")
                || uri.startsWith("/api/system/dept/")
                || uri.startsWith("/api/system/env/");
    }
}
