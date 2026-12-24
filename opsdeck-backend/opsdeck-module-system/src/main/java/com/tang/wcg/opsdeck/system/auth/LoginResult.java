package com.tang.wcg.opsdeck.system.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.List;

/**
 * 登录结果：账号密码校验通过后返回可选范围，由用户选择部门与环境后换取短令牌。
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
