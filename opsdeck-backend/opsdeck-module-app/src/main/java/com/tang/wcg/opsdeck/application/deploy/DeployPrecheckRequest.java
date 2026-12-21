package com.tang.wcg.opsdeck.application.deploy;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 部署预检入参，字段与创建任务一致，前端可以在同一份数据上先预检再提交。
 */
public record DeployPrecheckRequest(
        @NotNull(message = "请选择服务") Long serviceId,
        @NotNull(message = "请选择版本") Long versionId,
        @NotEmpty(message = "请至少选择一个部署目标") @Valid List<DeployItemRequest> items
) {
}
