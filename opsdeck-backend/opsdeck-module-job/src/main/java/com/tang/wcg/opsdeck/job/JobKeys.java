package com.tang.wcg.opsdeck.job;

/**
 * 内置定时任务键，与 opsdeck_job.job_key 及 Redis 锁后缀保持一致。
 */
public final class JobKeys {

    public static final String SERVER_PROBE = "server-probe";
    public static final String HOST_META_SYNC = "host-meta-sync";
    public static final String METRIC_COLLECT = "metric-collect";
    public static final String METRIC_AGGREGATE = "metric-aggregate";
    public static final String METRIC_CLEANUP_RAW = "metric-cleanup-raw";
    public static final String METRIC_CLEANUP_HOURLY = "metric-cleanup-hourly";
    public static final String INSTANCE_STATUS = "instance-status";
    public static final String AUDIT_CLEANUP = "audit-cleanup";

    private JobKeys() {
    }
}
