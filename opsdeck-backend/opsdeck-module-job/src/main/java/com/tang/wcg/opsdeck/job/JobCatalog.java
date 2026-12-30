package com.tang.wcg.opsdeck.job;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置定时任务目录：任务清单、默认表达式、间隔范围与锁窗口的唯一代码定义。
 */
public final class JobCatalog {

    private static final Map<String, JobDefinition> DEFINITIONS = new LinkedHashMap<>();

    static {
        def(new JobDefinition(JobKeys.SERVER_PROBE, "服务器探活", JobGroup.SERVER, ScheduleType.INTERVAL,
                "30", 10, 600, null,
                "主动探测服务器在线状态，连续 3 次失败判定失联/离线"));
        def(new JobDefinition(JobKeys.HOST_META_SYNC, "主机信息同步", JobGroup.SERVER, ScheduleType.CRON,
                "0 15 3 * * ?", null, null, Duration.ofMinutes(30),
                "每日同步 SSH 服务器的操作系统、CPU 架构与核数"));
        def(new JobDefinition(JobKeys.METRIC_COLLECT, "指标采集", JobGroup.METRIC, ScheduleType.INTERVAL,
                "60", 10, 3600, null,
                "采集在线服务器的 CPU、内存、磁盘与网络指标"));
        def(new JobDefinition(JobKeys.METRIC_AGGREGATE, "指标小时聚合", JobGroup.METRIC, ScheduleType.CRON,
                "0 5 * * * ?", null, null, Duration.ofMinutes(30),
                "每小时把上一小时原始指标聚合为小时粒度"));
        def(new JobDefinition(JobKeys.METRIC_CLEANUP_RAW, "原始指标清理", JobGroup.METRIC, ScheduleType.CRON,
                "0 10 2 * * ?", null, null, Duration.ofHours(2),
                "按保留天数清理过期原始指标"));
        def(new JobDefinition(JobKeys.METRIC_CLEANUP_HOURLY, "聚合指标清理", JobGroup.METRIC, ScheduleType.CRON,
                "0 20 2 * * ?", null, null, Duration.ofHours(1),
                "按保留天数清理过期聚合指标"));
        def(new JobDefinition(JobKeys.INSTANCE_STATUS, "实例状态巡检", JobGroup.INSTANCE, ScheduleType.INTERVAL,
                "30", 10, 600, null,
                "巡检运行中实例进程，发现被手工停止时标记异常退出"));
        def(new JobDefinition(JobKeys.AUDIT_CLEANUP, "过期操作台账清理", JobGroup.AUDIT, ScheduleType.CRON,
                "0 30 2 * * ?", null, null, Duration.ofMinutes(30),
                "按保留天数清理过期操作台账"));
    }

    private JobCatalog() {
    }

    private static void def(JobDefinition definition) {
        DEFINITIONS.put(definition.key(), definition);
    }

    public static List<JobDefinition> all() {
        return List.copyOf(DEFINITIONS.values());
    }

    public static JobDefinition get(String key) {
        JobDefinition definition = DEFINITIONS.get(key);
        if (definition == null) {
            throw new IllegalArgumentException("未知定时任务：" + key);
        }
        return definition;
    }
}
