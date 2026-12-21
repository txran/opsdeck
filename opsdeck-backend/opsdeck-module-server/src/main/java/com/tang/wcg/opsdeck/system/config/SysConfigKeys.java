package com.tang.wcg.opsdeck.system.config;

import java.util.List;

/**
 * 预置配置键（ADR-016）。键一旦发布就是契约，重命名等于破坏历史配置。
 * <p>
 * 下面的默认值与 {@code upgrade/20261204-04-sys-config.sql} 的预置值保持一致，
 * 只在配置值被手工改坏时兜底；正常读取路径始终以库里的值为准。
 */
public final class SysConfigKeys {

    public static final String METRIC_COLLECT_ENABLED = "metric.collect.enabled";
    public static final String METRIC_COLLECT_INTERVAL_SEC = "metric.collect.interval.sec";
    public static final String METRIC_RAW_RETAIN_DAYS = "metric.raw.retain.days";
    public static final String METRIC_AGG_RETAIN_DAYS = "metric.agg.retain.days";
    public static final String SERVER_PROBE_INTERVAL_SEC = "server.probe.interval.sec";

    /** 平台启动必须存在的配置项；缺任何一项都说明初始化脚本没跑全。 */
    public static final List<String> REQUIRED = List.of(
            METRIC_COLLECT_ENABLED, METRIC_COLLECT_INTERVAL_SEC, METRIC_RAW_RETAIN_DAYS,
            METRIC_AGG_RETAIN_DAYS, SERVER_PROBE_INTERVAL_SEC);

    private SysConfigKeys() {
    }

    public static int defaultInt(String key) {
        return switch (key) {
            case METRIC_COLLECT_INTERVAL_SEC -> 60;
            case METRIC_RAW_RETAIN_DAYS -> 7;
            case METRIC_AGG_RETAIN_DAYS -> 90;
            case SERVER_PROBE_INTERVAL_SEC -> 30;
            default -> 0;
        };
    }

    /** 当前唯一的布尔项默认开启；配置值损坏时按预置值继续采集。 */
    public static boolean defaultBool() {
        return true;
    }
}
