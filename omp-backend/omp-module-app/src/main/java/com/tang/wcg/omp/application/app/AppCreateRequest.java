package com.tang.wcg.omp.application.app;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新建服务（PRD FR-07）。编码会成为服务器上的目录名，所以只允许小写字母、数字与中划线。
 */
public record AppCreateRequest(
        @NotBlank(message = "服务编码不能为空")
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,63}$",
                message = "服务编码只能用小写字母、数字和中划线，长度 2~64，且不能以中划线开头")
        String appCode,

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
