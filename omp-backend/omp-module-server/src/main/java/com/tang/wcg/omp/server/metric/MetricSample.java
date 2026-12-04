package com.tang.wcg.omp.server.metric;

import java.math.BigDecimal;
import java.util.List;

/**
 * 一次指标采样的结果，SSH 与 Agent 两种来源最终都转成它再落库。
 *
 * @param cpuUsage   CPU 使用率 %
 * @param memUsage   内存使用率 %
 * @param diskUsage  使用率最高的挂载点 %
 * @param diskDetail 各挂载点明细，JSON 文本
 */
public record MetricSample(
        BigDecimal cpuUsage,
        BigDecimal memUsage,
        BigDecimal diskUsage,
        String diskDetail,
        BigDecimal load1m,
        BigDecimal load5m,
        BigDecimal load15m
) {

    /** 挂载点明细，写入 disk_detail */
    public record DiskItem(String mount, long totalMb, long usedMb, BigDecimal usage) {
    }

    public static MetricSample empty(List<DiskItem> disks) {
        return new MetricSample(null, null, null, null, null, null, null);
    }
}
