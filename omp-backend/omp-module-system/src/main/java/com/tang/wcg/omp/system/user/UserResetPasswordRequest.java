package com.tang.wcg.omp.system.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserResetPasswordRequest(
        @NotNull Long id,
        @NotBlank @Size(min = 10, max = 128) String password
) {
}