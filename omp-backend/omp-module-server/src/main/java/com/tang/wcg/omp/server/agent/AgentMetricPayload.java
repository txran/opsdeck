package com.tang.wcg.omp.server.agent;

import java.math.BigDecimal;

/**
 * 心跳上报的指标（技术设计 7.6）。与 SSH 模式采集到的字段保持一致。
 *
 * @param cpuUsage   CPU 使用率 %
 * @param memUsage   内存使用率 %
 * @param diskUsage  使用率最高的挂载点 %
 * @param diskDetail 各挂载点明细，JSON 文本
 */
public record AgentMetricPayload(
        BigDecimal cpuUsage,
        BigDecimal memUsage,
        BigDecimal diskUsage,
        String diskDetail,
        BigDecimal load1m,
        BigDecimal load5m,
        BigDecimal load15m,
        Long netInKb,
        Long netOutKb
) {
}
