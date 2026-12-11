package com.tang.wcg.omp.system.auth;

/**
 * 登录/切换时可选的（部门, 环境）范围。
 */
public record ScopeOption(
        Long departmentId,
        String departmentName,
        Long environmentId,
        String environmentName
) {
}