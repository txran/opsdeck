package com.tang.wcg.opsdeck.web.auth;

import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.system.auth.AuthService;
import com.tang.wcg.opsdeck.system.auth.ChangePasswordRequest;
import com.tang.wcg.opsdeck.system.auth.LoginRequest;
import com.tang.wcg.opsdeck.system.auth.LoginResult;
import com.tang.wcg.opsdeck.system.auth.MeVO;
import com.tang.wcg.opsdeck.system.auth.ScopeOption;
import com.tang.wcg.opsdeck.system.auth.SelectScopeRequest;
import com.tang.wcg.opsdeck.system.auth.SwitchScopeRequest;
import com.tang.wcg.opsdeck.system.auth.TokenService;
import com.tang.wcg.opsdeck.system.auth.UserPrincipal;
import com.tang.wcg.opsdeck.web.config.ClientIpResolver;
import com.tang.wcg.opsdeck.web.config.TokenCookieService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 登录、范围选择/切换、改密、退出。
 * 登录后签发长令牌（标识用户）；选定范围后签发短令牌（绑定部门+环境）；切换范围换新短令牌。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final TokenService tokenService;
    private final TokenCookieService cookieService;

    @PostMapping("/login")
    public Result<LoginResult> login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest httpRequest,
                                     HttpServletResponse httpResponse) {
        httpRequest.setAttribute("audit.username", request.username());
        LoginResult result = authService.login(request, ClientIpResolver.resolve(httpRequest));
        if (result.principal() != null) {
            cookieService.writeLong(httpResponse, tokenService.issueLong(result.principal().getUserId()));
            cookieService.writeShort(httpResponse, tokenService.issueShort(result.principal()));
        } else {
            cookieService.writeLong(httpResponse, tokenService.issueLong(result.userId()));
        }
        return Result.ok(result);
    }

    /** 长令牌换取绑定了当前部门+环境的短令牌 */
    @PostMapping("/selectScope")
    public Result<MeVO> selectScope(@Valid @RequestBody SelectScopeRequest request,
                                    @AuthenticationPrincipal UserPrincipal principal,
                                    HttpServletResponse httpResponse) {
        UserPrincipal scoped = authService.selectScope(
                principal.getUserId(), request.departmentId(), request.environmentId());
        cookieService.writeShort(httpResponse, tokenService.issueShort(scoped));
        return Result.ok(authService.me(scoped));
    }

    /** 切换部门/环境：作废旧短令牌，签发新短令牌；长令牌不变 */
    @PostMapping("/switchScope")
    public Result<MeVO> switchScope(@Valid @RequestBody SwitchScopeRequest request,
                                    @AuthenticationPrincipal UserPrincipal principal,
                                    HttpServletRequest httpRequest,
                                    HttpServletResponse httpResponse) {
        tokenService.deleteShort(cookieService.readShort(httpRequest));
        UserPrincipal scoped = authService.switchScope(
                principal.getUserId(), request.departmentId(), request.environmentId());
        cookieService.writeShort(httpResponse, tokenService.issueShort(scoped));
        return Result.ok(authService.me(scoped));
    }

    /** 长令牌可用：登录页在超管管理部门/环境后刷新可选范围 */
    @GetMapping("/scopes")
    public Result<List<ScopeOption>> scopes(@AuthenticationPrincipal UserPrincipal principal) {
        return Result.ok(authService.scopes(principal));
    }

    @GetMapping("/me")
    public Result<MeVO> me(@AuthenticationPrincipal UserPrincipal principal) {
        return Result.ok(authService.me(principal));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        tokenService.deleteLong(cookieService.readLong(request));
        tokenService.deleteShort(cookieService.readShort(request));
        cookieService.clearAll(response);
        return Result.ok();
    }

    @PostMapping("/changePassword")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                       @AuthenticationPrincipal UserPrincipal principal,
                                       HttpServletRequest httpRequest,
                                       HttpServletResponse httpResponse) {
        authService.changePassword(principal, request);
        tokenService.deleteShort(cookieService.readShort(httpRequest));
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
        cookieService.writeShort(httpResponse, tokenService.issueShort(updated));
        return Result.ok();
    }
}
