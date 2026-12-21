package com.tang.wcg.opsdeck.server.metric;

import java.math.BigDecimal;
import java.util.List;

/**
 * 一次指标采样的结果，SSH 与 Agent 两种来源最终都转成它再落库。
 * <p>
 * 使用率与绝对值同时存：前者看趋势，后者回答「还剩多少」。采集失败的值留 null，不写 0。
 */
public record MetricSample(
        BigDecimal cpuUsage,
        BigDecimal memUsage,
        Long memTotalMb,
        Long memUsedMb,
        BigDecimal diskUsage,
        Long diskTotalMb,
        Long diskUsedMb,
        String diskDetail,
        BigDecimal load1m,
        BigDecimal load5m,
        BigDecimal load15m,
        Long netInKb,
        Long netOutKb
) {

    /** 挂载点明细，写入 disk_detail */
    public record DiskItem(String mount, long totalMb, long usedMb, BigDecimal usage) {
    }

    public static MetricSample empty(List<DiskItem> disks) {
        return new MetricSample(null, null, null, null, null, null, null, null,
                null, null, null, null, null);
    }
}
