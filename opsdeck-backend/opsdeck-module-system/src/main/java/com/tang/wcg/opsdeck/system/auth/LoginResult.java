package com.tang.wcg.opsdeck.system.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * 登录结果：单范围直接返回当前主体与 me；多范围返回可选范围，由用户选择后换取短令牌。
 */
public record LoginResult(
        boolean needScope,
        List<ScopeOption> scopes,
        boolean superAdmin,
        @JsonIgnore UserPrincipal principal,
        @JsonIgnore Long userId,
        MeVO me
) {
}
