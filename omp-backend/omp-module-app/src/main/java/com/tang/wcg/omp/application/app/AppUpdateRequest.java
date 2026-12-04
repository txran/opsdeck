package com.tang.wcg.omp.application.app;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 编辑服务。服务编码创建后不可改：它已经作为服务器的目录名存在，改了会让存量实例找不到目录。
 */
public record AppUpdateRequest(
        @NotBlank(message = "服务名称不能为空")
        @Size(max = 128, message = "服务名称不能超过 128 个字符")
        String appName,

        @Size(max = 500, message = "描述不能超过 500 个字符")
        String description,

        @Size(max = 64, message = "分组不能超过 64 个字符")
        String groupName,

        @Min(value = 1, message = "默认端口必须在 1 到 65535 之间")
        @Max(value = 65535, message = "默认端口必须在 1 到 65535 之间")
        Integer defaultPort,

        String startCmdTemplate,
        String defaultJvmArgs,
        String defaultProgArgs,
        String envJson,
        String tags
) {
}
