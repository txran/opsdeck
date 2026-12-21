package com.tang.wcg.opsdeck.server.metric;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 列表页使用的最新指标快照；写 Redis 缓存，避免每次列表都回表查明细。
 */
public record MetricLatest(
        BigDecimal cpuUsage,
        BigDecimal memUsage,
        Long memTotalMb,
        Long memUsedMb,
        BigDecimal diskUsage,
        Long diskTotalMb,
        Long diskUsedMb,
        LocalDateTime collectTime
) {
}
