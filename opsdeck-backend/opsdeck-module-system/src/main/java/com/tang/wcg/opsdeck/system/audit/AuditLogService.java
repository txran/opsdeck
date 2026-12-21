package com.tang.wcg.opsdeck.system.audit;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 操作台账：业务线程只入队，单线程消费者落库；队列满时丢弃并打 error，不影响业务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final int QUEUE_CAPACITY = 10_000;
    private static final int CLEAN_BATCH = 10_000;

    private final AuditLogMapper auditLogMapper;
    private final ScheduledTaskLock scheduledTaskLock;
    private final DataScopeService dataScopeService;

    private final BlockingQueue<AuditLog> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private Thread writer;

    @Value("${opsdeck.audit.retain-days:90}")
    private long retainDays;

    @PostConstruct
    public void start() {
        writer = new Thread(this::consume, "opsdeck-audit-writer");
        writer.setDaemon(true);
        writer.start();
    }

    @PreDestroy
    public void stop() {
        if (writer != null) {
            writer.interrupt();
        }
    }

    public void record(AuditLog entry) {
        if (!queue.offer(entry)) {
            log.error("操作台账队列已满，丢弃一条记录 uri={}", entry.getRequestUri());
        }
    }

    public IPage<AuditLog> page(AuditLogQuery query) {
        var wrapper = Wrappers.<AuditLog>lambdaQuery()
                .eq(StringUtils.hasText(query.getUsername()), AuditLog::getUsername, query.getUsername())
                .like(StringUtils.hasText(query.getRequestUri()), AuditLog::getRequestUri, query.getRequestUri())
                .eq(query.getSuccess() != null, AuditLog::getSuccess, query.getSuccess())
                .ge(query.getStartTime() != null, AuditLog::getRequestTime, query.getStartTime())
                .le(query.getEndTime() != null, AuditLog::getRequestTime, query.getEndTime())
                .orderByDesc(AuditLog::getRequestTime);
        if (!query.isAll()) {
            DataScope scope = dataScopeService.current();
            Long departmentId = query.getDepartmentId() != null
                    ? query.getDepartmentId() : scope.departmentId();
            Long environmentId = query.getEnvironmentId() != null
                    ? query.getEnvironmentId() : scope.environmentId();
            wrapper.eq(AuditLog::getDepartmentId, departmentId)
                    .eq(AuditLog::getEnvironmentId, environmentId);
        }
        return auditLogMapper.selectPage(
                Page.of(Math.max(1, query.getPageNum()), Math.min(200, Math.max(1, query.getPageSize()))),
                wrapper);
    }

    public AuditLog getById(Long id) {
        return auditLogMapper.selectById(id);
    }

    /** 每天 02:30 清理过期台账；多实例用 Redis 锁保证只跑一轮 */
    @Scheduled(cron = "0 30 2 * * ?")
    public void cleanup() {
        if (!scheduledTaskLock.tryAcquire("audit-cleanup", Duration.ofMinutes(30))) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(retainDays);
        long total = 0;
        while (true) {
            List<AuditLog> batch = auditLogMapper.selectList(Wrappers.<AuditLog>lambdaQuery()
                    .select(AuditLog::getId)
                    .lt(AuditLog::getRequestTime, cutoff)
                    .last("LIMIT " + CLEAN_BATCH));
            if (batch.isEmpty()) {
                break;
            }
            List<Long> ids = batch.stream().map(AuditLog::getId).toList();
            total += auditLogMapper.deleteBatchIds(ids);
            if (batch.size() < CLEAN_BATCH) {
                break;
            }
        }
        if (total > 0) {
            log.info("清理过期操作台账 {} 条，截止 {}", total, cutoff);
        }
    }

    private void consume() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                AuditLog entry = queue.poll(1, TimeUnit.SECONDS);
                if (entry != null) {
                    auditLogMapper.insert(entry);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.error("写入操作台账失败：{}", e.getMessage(), e);
            }
        }
    }

    /** 测试用：等待队列排空（最多等待 timeoutMillis） */
    public void drain(long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (!queue.isEmpty() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}