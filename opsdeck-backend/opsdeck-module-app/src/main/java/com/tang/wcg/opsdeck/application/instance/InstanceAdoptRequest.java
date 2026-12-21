package com.tang.wcg.opsdeck.application.instance;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 纳管存量实例（技术设计 FR-15）：服务器上已经在跑的 jar 登记进平台，不重新部署。
 * 纳管后平台会按同样的目录约定接管启停，所以安装目录必须与平台约定一致。
 */
public record InstanceAdoptRequest(
        @NotNull(message = "请选择服务") Long serviceId,
        @NotNull(message = "请选择服务器") Long serverId,
        @NotNull(message = "端口不能为空")
        @Min(value = 1, message = "端口必须在 1 到 65535 之间")
        @Max(value = 65535, message = "端口必须在 1 到 65535 之间")
        Integer port,

        @NotBlank(message = "安装目录不能为空") String installDir,
        String jdkPath,
        Long versionId,
        String startCmd,
        String jvmArgs,
        String progArgs,
        String envJson
) {
}
