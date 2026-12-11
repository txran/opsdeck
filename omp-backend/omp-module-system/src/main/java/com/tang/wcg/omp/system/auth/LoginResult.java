package com.tang.wcg.omp.system.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * 登录第一步结果：单范围直接返回 principal；多范围返回预认证令牌与可选范围。
 */
public record LoginResult(
        boolean needScope,
        String preAuthToken,
        List<ScopeOption> scopes,
        @JsonIgnore UserPrincipal principal,
        MeVO me
) {
}