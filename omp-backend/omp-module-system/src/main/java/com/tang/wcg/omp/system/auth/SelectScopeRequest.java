package com.tang.wcg.omp.system.auth;

import jakarta.validation.constraints.NotNull;

public record SelectScopeRequest(
        @NotNull Long departmentId,
        @NotNull Long environmentId
) {
}
