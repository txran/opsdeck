package com.tang.wcg.omp.system.role;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record RolePermissionUpdateRequest(
        @NotNull Long roleId,
        List<Long> permissionIds
) {
}