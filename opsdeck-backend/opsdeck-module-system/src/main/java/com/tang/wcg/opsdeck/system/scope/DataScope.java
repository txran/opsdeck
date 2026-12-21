package com.tang.wcg.opsdeck.system.scope;

import java.util.Set;

/**
 * 当前登录上下文的数据范围：部门子树 + 当前环境。
 */
public record DataScope(
        Long departmentId,
        Long environmentId,
        Set<Long> departmentIds,
        boolean superAdmin
) {

    public boolean allows(Long targetDepartmentId, Long targetEnvironmentId) {
        return targetDepartmentId != null
                && targetEnvironmentId != null
                && environmentId != null
                && environmentId.equals(targetEnvironmentId)
                && departmentIds.contains(targetDepartmentId);
    }
}