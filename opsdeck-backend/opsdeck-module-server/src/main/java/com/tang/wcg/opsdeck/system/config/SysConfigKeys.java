package com.tang.wcg.opsdeck.system.config;

import java.util.List;

/**
 * 预置配置键（ADR-016）。键一旦发布就是契约，重命名等于破坏历史配置。
 * <p>
 * 调度开关与频率已迁到 opsdeck_job（ADR-019），这里只保留指标保留天数两项。
 */
public final class SysConfigKeys {

    public static final String METRIC_RAW_RETAIN_DAYS = "metric.raw.retain.days";
    public static final String METRIC_AGG_RETAIN_DAYS = "metric.agg.retain.days";

    /** 平台启动必须存在的配置项；缺任何一项都说明初始化脚本没跑全。 */
    public static final List<String> REQUIRED = List.of(
            METRIC_RAW_RETAIN_DAYS, METRIC_AGG_RETAIN_DAYS);

    private SysConfigKeys() {
    }

    public static int defaultInt(String key) {
        return switch (key) {
            case METRIC_RAW_RETAIN_DAYS -> 7;
            case METRIC_AGG_RETAIN_DAYS -> 90;
            default -> 0;
        };
    }
}
