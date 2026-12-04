package com.tang.wcg.omp.system.config;

/**
 * 预置配置键（ADR-016）。键一旦发布就是契约，重命名等于破坏历史配置。
 */
public final class SysConfigKeys {

    public static final String METRIC_COLLECT_ENABLED = "metric.collect.enabled";
    public static final String METRIC_COLLECT_INTERVAL_SEC = "metric.collect.interval.sec";
    public static final String METRIC_RAW_RETAIN_DAYS = "metric.raw.retain.days";
    public static final String METRIC_AGG_RETAIN_DAYS = "metric.agg.retain.days";
    public static final String SERVER_PROBE_INTERVAL_SEC = "server.probe.interval.sec";

    private SysConfigKeys() {
    }
}
