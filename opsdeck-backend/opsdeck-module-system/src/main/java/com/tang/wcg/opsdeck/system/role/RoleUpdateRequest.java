package com.tang.wcg.opsdeck.system.role;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RoleUpdateRequest(
        @NotNull Long id,
        @NotBlank @Size(max = 128) String roleName,
        @Size(max = 255) String roleDesc,
        Integer sort
) {
}