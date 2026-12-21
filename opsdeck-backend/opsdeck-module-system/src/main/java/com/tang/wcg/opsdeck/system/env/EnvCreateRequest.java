package com.tang.wcg.opsdeck.system.env;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EnvCreateRequest(
        @NotNull Long departmentId,
        @NotBlank @Size(max = 64) String envCode,
        @NotBlank @Size(max = 128) String envName,
        Integer sort
) {
}