package com.tang.wcg.omp.server.agent;

/**
 * Agent 心跳请求：上报指标 + 上一轮要求监控的进程存活结果（技术设计 7.2、7.7）。
 */
public record AgentHeartbeatRequest(
        AgentMetricPayload metrics,
        java.util.List<AgentProcReport> procReports,
        String agentVersion
) {
}
