package com.tang.wcg.opsdeck.system.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserResetPasswordRequest(
        @NotNull Long id,
        @NotBlank @Size(max = 2048) String passwordCipher
) {
}
