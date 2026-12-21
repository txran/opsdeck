package com.tang.wcg.opsdeck.system.user;

import com.tang.wcg.opsdeck.system.scope.ScopePair;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UserCreateRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(max = 128) String displayName,
        @NotBlank @Size(max = 2048) String passwordCipher,
        List<Long> roleIds,
        List<ScopePair> scopes
) {
}
