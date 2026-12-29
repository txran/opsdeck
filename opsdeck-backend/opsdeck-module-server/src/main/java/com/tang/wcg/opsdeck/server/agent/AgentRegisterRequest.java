package com.tang.wcg.opsdeck.server.agent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Agent 注册请求（技术设计 7.2）。注册码一次性，注册成功后平台自动创建服务器记录。
 * hostIp 是 Agent 上报的出口地址，不是请求来源（平台在 Nginx 后面）；
 * 只允许 IP / 主机名字符，避免拼进 healthz URL 时改变目标地址。
 */
public record AgentRegisterRequest(
        @NotBlank(message = "注册码不能为空") String code,
        String hostname,
        @Pattern(regexp = "[A-Za-z0-9._:%\\-\\[\\]]{1,255}",
                message = "hostIp 只能包含 IP 或主机名字符") String hostIp,
        Integer port,
        String osName,
        String cpuArch,
        Integer cpuCores,
        String agentVersion,
        String homeDir
) {
}
