package com.tang.wcg.opsdeck.application.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 编辑服务。服务编码创建后不可改：它已经作为服务器的目录名存在，改了会让存量实例找不到目录。
 */
public record AppUpdateRequest(
        @NotBlank(message = "服务名称不能为空")
        @Size(max = 128, message = "服务名称不能超过 128 个字符")
        String serviceName,

        String startCmdTemplate,
        String defaultJvmArgs,
        String defaultProgArgs,
        String envJson
) {
}
