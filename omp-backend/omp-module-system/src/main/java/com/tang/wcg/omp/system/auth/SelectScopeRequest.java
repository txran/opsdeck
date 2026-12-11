package com.tang.wcg.omp.system.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SelectScopeRequest(
        @NotBlank String preAuthToken,
        @NotNull Long departmentId,
        @NotNull Long environmentId
) {
}