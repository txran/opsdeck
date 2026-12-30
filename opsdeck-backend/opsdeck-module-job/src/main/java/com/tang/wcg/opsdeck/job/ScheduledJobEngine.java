package com.tang.wcg.opsdeck.job;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * 定时任务动态调度引擎（ADR-019）。
 * <p>
 * 启动时加载 opsdeck_job 并排程；写入配置的实例立即 reload，其他实例每 15 秒轮询重载；
 * 只有启停或表达式变化的任务才会取消并重新排程。停用用 cancel(false)，不中断正在执行的一轮。
 */
@Slf4j
@Component
public class ScheduledJobEngine {

    private static final Duration POLL_INTERVAL = Duration.ofSeconds(15);

    private final ScheduledJobMapper jobMapper;
    private final JobRunner jobRunner;
    private final TaskScheduler scheduler;

    /** 整体替换而不是 clear+putAll：轮询刷新窗口内读取方不会看到残缺列表 */
    private volatile Map<String, ScheduledJob> cache = Map.of();
    private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> nextFireTimes = new ConcurrentHashMap<>();
    private ScheduledFuture<?> pollFuture;

    public ScheduledJobEngine(ScheduledJobMapper jobMapper,
                              JobRunner jobRunner,
                              @Qualifier(JobSchedulingConfig.JOB_TASK_SCHEDULER) TaskScheduler scheduler) {
        this.jobMapper = jobMapper;
        this.jobRunner = jobRunner;
        this.scheduler = scheduler;
    }

    @PostConstruct
    public void start() {
        reload();
        pollFuture = scheduler.scheduleWithFixedDelay(this::poll, POLL_INTERVAL);
    }

    @PreDestroy
    public void shutdown() {
        if (pollFuture != null) {
            pollFuture.cancel(false);
        }
        futures.values().forEach(future -> future.cancel(false));
        futures.clear();
    }

    /** 启动、写配置与轮询共用；缺少预置任务行直接失败。 */
    public synchronized void reload() {
        List<ScheduledJob> rows = jobMapper.selectList(
                Wrappers.<ScheduledJob>lambdaQuery().orderByAsc(ScheduledJob::getId));
        Map<String, ScheduledJob> loaded = new HashMap<>();
        for (ScheduledJob row : rows) {
            loaded.put(row.getJobKey(), row);
        }
        Map<String, ScheduledJob> nextCache = new HashMap<>();
        for (JobDefinition def : JobCatalog.all()) {
            ScheduledJob row = loaded.get(def.key());
            if (row == null) {
                throw new IllegalStateException("定时任务配置缺少预置项：" + def.key()
                        + "，请执行数据库初始化/升级脚本");
            }
            String original = row.getScheduleExpr();
            String effective = JobScheduleRules.effectiveExpr(def, original);
            if (!Objects.equals(original, effective)) {
                log.error("定时任务 {} 的调度表达式 {} 非法，暂按默认值 {} 运行",
                        def.key(), original, effective);
            }
            ScheduledJob snapshot = snapshot(row);
            snapshot.setScheduleExpr(effective);
            nextCache.put(def.key(), snapshot);

            ScheduledJob previous = cache.get(def.key());
            boolean scheduleChanged = previous == null
                    || !Objects.equals(previous.getEnabled(), snapshot.getEnabled())
                    || !Objects.equals(previous.getScheduleExpr(), snapshot.getScheduleExpr());
            if (scheduleChanged) {
                scheduleJob(snapshot, effective);
            }
        }
        cache = Map.copyOf(nextCache);
    }

    public List<ScheduledJob> jobs() {
        Map<String, ScheduledJob> snapshot = cache;
        return JobCatalog.all().stream()
                .map(def -> snapshot(snapshot.get(def.key())))
                .filter(Objects::nonNull)
                .toList();
    }

    public LocalDateTime nextFireTime(ScheduledJob job) {
        if (job == null || !Boolean.TRUE.equals(job.getEnabled())) {
            return null;
        }
        JobDefinition def = JobCatalog.get(job.getJobKey());
        if (def.type() == ScheduleType.CRON) {
            try {
                return CronExpression.parse(job.getScheduleExpr()).next(LocalDateTime.now());
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        int seconds = JobScheduleRules.intervalSeconds(job.getScheduleExpr());
        return nextFireTimes.getOrDefault(job.getJobKey(), LocalDateTime.now().plusSeconds(seconds));
    }

    private void scheduleJob(ScheduledJob row, String expr) {
        String key = row.getJobKey();
        ScheduledFuture<?> existing = futures.remove(key);
        if (existing != null) {
            existing.cancel(false);
        }
        if (!Boolean.TRUE.equals(row.getEnabled())) {
            nextFireTimes.remove(key);
            return;
        }
        JobDefinition def = JobCatalog.get(key);
        Runnable task;
        if (def.type() == ScheduleType.INTERVAL) {
            int seconds = JobScheduleRules.intervalSeconds(expr);
            task = () -> {
                try {
                    jobRunner.run(def, expr);
                } finally {
                    nextFireTimes.put(key, LocalDateTime.now().plusSeconds(seconds));
                }
            };
            Instant start = Instant.now().plusSeconds(seconds);
            ScheduledFuture<?> future = scheduler.scheduleWithFixedDelay(task, start, Duration.ofSeconds(seconds));
            putFuture(key, future);
            nextFireTimes.put(key, LocalDateTime.now().plusSeconds(seconds));
        } else {
            task = () -> jobRunner.run(def, expr);
            ScheduledFuture<?> future = scheduler.schedule(task, new CronTrigger(expr));
            putFuture(key, future);
            nextFireTimes.remove(key);
        }
    }

    private void putFuture(String key, ScheduledFuture<?> future) {
        if (future != null) {
            futures.put(key, future);
        }
    }

    private void poll() {
        try {
            reload();
        } catch (Exception e) {
            log.warn("定时任务配置刷新失败：{}", e.getMessage());
        }
    }

    private static ScheduledJob snapshot(ScheduledJob source) {
        if (source == null) {
            return null;
        }
        ScheduledJob copy = new ScheduledJob();
        copy.setId(source.getId());
        copy.setJobKey(source.getJobKey());
        copy.setJobName(source.getJobName());
        copy.setJobGroup(source.getJobGroup());
        copy.setScheduleType(source.getScheduleType());
        copy.setScheduleExpr(source.getScheduleExpr());
        copy.setEnabled(source.getEnabled());
        copy.setDescription(source.getDescription());
        copy.setCreateTime(source.getCreateTime());
        copy.setUpdateTime(source.getUpdateTime());
        return copy;
    }
}
