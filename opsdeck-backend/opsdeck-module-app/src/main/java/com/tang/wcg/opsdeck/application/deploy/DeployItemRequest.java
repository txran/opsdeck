package com.tang.wcg.opsdeck.application.deploy;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 部署的单个实例配置（PRD FR-08）。
 * <p>
 * 启动命令与 JVM 参数都可以在这里逐实例覆盖；留空表示沿用服务级默认值。
 * 重新部署已有实例时传 instanceId，其余字段留空即沿用实例当前配置。
 */
public record DeployItemRequest(
        Long instanceId,
        Long serverId,

        @Min(value = 1, message = "端口必须在 1 到 65535 之间")
        @Max(value = 65535, message = "端口必须在 1 到 65535 之间")
        Integer port,

        String jdkPath,
        String startCmd,
        String jvmArgs,
        String progArgs,
        String envJson
) {
}
