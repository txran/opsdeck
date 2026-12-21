package com.tang.wcg.opsdeck.system.scope;

import jakarta.validation.constraints.NotNull;

/**
 * 用户授权范围中的一个（部门, 环境）对。
 */
public record ScopePair(
        @NotNull Long departmentId,
        @NotNull Long environmentId
) {
}