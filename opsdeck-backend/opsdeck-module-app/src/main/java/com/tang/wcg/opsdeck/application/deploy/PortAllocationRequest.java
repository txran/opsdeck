package com.tang.wcg.opsdeck.application.deploy;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 按服务器端口池为新实例分配端口。
 */
public record PortAllocationRequest(
        @NotEmpty(message = "请选择服务器") List<Long> serverIds
) {
}
