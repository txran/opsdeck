package com.tang.wcg.opsdeck.job;

import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 定时任务执行器：本机并发跳过、Redis 多实例互斥与异常兜底统一在这里处理。
 * 任务执行体只关心业务动作，不再各自加锁。
 */
@Slf4j
@Component
public class JobRunner {

    private final ScheduledTaskLock taskLock;
    private final Map<String, JobHandler> handlers;
    private final Map<String, AtomicBoolean> running = new ConcurrentHashMap<>();

    public JobRunner(ScheduledTaskLock taskLock, List<JobHandler> handlers) {
        this.taskLock = taskLock;
        Map<String, JobHandler> byKey = new HashMap<>();
        for (JobHandler handler : handlers) {
            JobHandler duplicate = byKey.put(handler.jobKey(), handler);
            if (duplicate != null) {
                throw new IllegalStateException("定时任务处理器重复：" + handler.jobKey());
            }
        }
        this.handlers = Map.copyOf(byKey);
    }

    public void run(JobDefinition def, String scheduleExpr) {
        AtomicBoolean inFlight = running.computeIfAbsent(def.key(), key -> new AtomicBoolean(false));
        if (!inFlight.compareAndSet(false, true)) {
            log.debug("定时任务上一轮尚未结束，跳过本轮 job={}", def.key());
            return;
        }
        try {
            Duration ttl = def.type() == ScheduleType.INTERVAL
                    ? Duration.ofSeconds(Math.max(1, JobScheduleRules.intervalSeconds(scheduleExpr)))
                    : def.lockTtl();
            if (!taskLock.tryAcquire(def.key(), ttl)) {
                return;
            }
            JobHandler handler = handlers.get(def.key());
            if (handler == null) {
                log.error("定时任务缺少执行体 job={}", def.key());
                return;
            }
            handler.execute();
        } catch (Exception e) {
            log.error("定时任务执行失败 job={}", def.key(), e);
        } finally {
            inFlight.set(false);
        }
    }
}
