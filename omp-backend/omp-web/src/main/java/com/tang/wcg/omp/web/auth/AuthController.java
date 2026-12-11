package com.tang.wcg.omp.web.auth;

import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.system.auth.AuthService;
import com.tang.wcg.omp.system.auth.ChangePasswordRequest;
import com.tang.wcg.omp.system.auth.LoginRequest;
import com.tang.wcg.omp.system.auth.LoginResult;
import com.tang.wcg.omp.system.auth.MeVO;
import com.tang.wcg.omp.system.auth.SelectScopeRequest;
import com.tang.wcg.omp.system.auth.SwitchScopeRequest;
import com.tang.wcg.omp.system.auth.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

/**
 * 登录、选上下文、切换上下文、退出、改密。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public Result<LoginResult> login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest httpRequest) {
        httpRequest.setAttribute("audit.username", request.username());
        LoginResult result = authService.login(request, clientIp(httpRequest));
        if (result.principal() != null) {
            establishSession(result.principal(), httpRequest);
        }
        return Result.ok(result);
    }

    @PostMapping("/selectScope")
    public Result<MeVO> selectScope(@Valid @RequestBody SelectScopeRequest request,
                                    HttpServletRequest httpRequest) {
        UserPrincipal principal = authService.selectScope(
                request.preAuthToken(), request.departmentId(), request.environmentId());
        establishSession(principal, httpRequest);
        return Result.ok(authService.me(principal));
    }

    @PostMapping("/switchScope")
    public Result<MeVO> switchScope(@Valid @RequestBody SwitchScopeRequest request,
                                    @AuthenticationPrincipal UserPrincipal principal,
                                    HttpServletRequest httpRequest) {
        UserPrincipal updated = authService.switchScope(
                principal, request.departmentId(), request.environmentId());
        establishSession(updated, httpRequest);
        return Result.ok(authService.me(updated));
    }

    @GetMapping("/me")
    public Result<MeVO> me(@AuthenticationPrincipal UserPrincipal principal) {
        return Result.ok(authService.me(principal));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return Result.ok();
    }

    @PostMapping("/changePassword")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                       @AuthenticationPrincipal UserPrincipal principal,
                                       HttpServletRequest httpRequest) {
        authService.changePassword(principal, request);
        UserPrincipal updated = new UserPrincipal(
                principal.getUserId(),
                principal.getUsername(),
                principal.getDisplayName(),
                principal.getDepartmentId(),
                principal.getEnvironmentId(),
                principal.getDepartmentIds(),
                principal.isSuperAdmin(),
                false,
                principal.getPermissions()
        );
        establishSession(updated, httpRequest);
        return Result.ok();
    }

    private void establishSession(UserPrincipal principal, HttpServletRequest request) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        request.getSession(true).setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}