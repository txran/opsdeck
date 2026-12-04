package com.tang.wcg.omp.server.agent;

import jakarta.validation.constraints.NotBlank;

/**
 * Agent 注册请求（技术设计 7.2）。注册码一次性，注册成功后平台自动创建服务器记录。
 * hostIp 是 Agent 上报的出口地址，不是请求来源（平台在 Nginx 后面）。
 */
public record AgentRegisterRequest(
        @NotBlank(message = "注册码不能为空") String code,
        String hostname,
        String hostIp,
        Integer port,
        String osName,
        String cpuArch,
        Integer cpuCores,
        String agentVersion
) {
}
