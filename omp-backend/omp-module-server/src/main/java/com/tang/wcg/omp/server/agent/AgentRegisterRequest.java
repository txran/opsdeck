package com.tang.wcg.omp.server.agent;

import jakarta.validation.constraints.NotBlank;

/**
 * Agent 注册请求（技术设计 7.2）。注册码一次性，注册成功后平台自动创建服务器记录。
 */
public record AgentRegisterRequest(
        @NotBlank(message = "注册码不能为空") String code,
        String hostname,
        String hostIp,
        String osName,
        String cpuArch,
        Integer cpuCores,
        Long memTotalMb,
        Long diskTotalMb,
        String agentVersion
) {
}
