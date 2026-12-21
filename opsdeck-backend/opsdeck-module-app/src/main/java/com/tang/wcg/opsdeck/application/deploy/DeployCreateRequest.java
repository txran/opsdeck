package com.tang.wcg.opsdeck.application.deploy;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 创建部署任务（PRD FR-09、FR-12）。一次提交可以包含多台服务器、多个端口。
 */
public record DeployCreateRequest(
        @NotNull(message = "请选择服务") Long serviceId,
        @NotNull(message = "请选择版本") Long versionId,
        @NotEmpty(message = "请至少选择一个部署目标") @Valid List<DeployItemRequest> items
) {
}
