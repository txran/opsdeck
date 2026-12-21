package com.tang.wcg.opsdeck.system.user;

import com.tang.wcg.opsdeck.system.scope.ScopePair;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UserUpdateRequest(
        @NotNull Long id,
        @NotBlank @Size(max = 128) String displayName,
        List<Long> roleIds,
        List<ScopePair> scopes
) {
}