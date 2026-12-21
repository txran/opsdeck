package com.tang.wcg.opsdeck.system.auth;

/**
 * 登录/切换时可选的（部门, 环境）范围。
 * environmentDepartmentName 是环境实际归属部门；父部门查看子部门环境时用于区分同名环境。
 */
public record ScopeOption(
        Long departmentId,
        String departmentName,
        Long environmentId,
        String environmentName,
        String environmentDepartmentName
) {
}
