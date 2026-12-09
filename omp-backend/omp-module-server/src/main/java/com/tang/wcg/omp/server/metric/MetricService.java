package com.tang.wcg.omp.server.metric;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.wcg.omp.system.config.SysConfigKeys;
import com.tang.wcg.omp.system.config.SysConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 指标读写（PRD FR-05，技术设计 7.6）。
 * <p>
 * 原始值与小时聚合分表；使用率与绝对值同时写；列表页最新指标走 Redis 缓存。
 * 保留天数从 omp_sys_config 读取，清理按批 5 万行物理删除。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MetricService {

    private static final String LATEST_KEY_PREFIX = "omp:metric:latest:";
    private static final int DELETE_BATCH = 50_000;
    private static final Duration LATEST_TTL = Duration.ofMinutes(10);

    private final ServerMetricMapper metricMapper;
    private final ServerMetricHourlyMapper hourlyMapper;
    private final SysConfigService sysConfigService;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    /** 写入一条原始指标，SSH 与 Agent 共用 */
    public void record(Long serverId, MetricSample sample) {
        if (sample == null) {
            return;
        }
        LocalDateTime collectTime = LocalDateTime.now().withNano(0);
        ServerMetric metric = new ServerMetric();
        metric.setServerId(serverId);
        metric.setCollectTime(collectTime);
        metric.setCpuUsage(sample.cpuUsage());
        metric.setMemUsage(sample.memUsage());
        metric.setMemTotalMb(sample.memTotalMb());
        metric.setMemUsedMb(sample.memUsedMb());
        metric.setDiskUsage(sample.diskUsage());
        metric.setDiskTotalMb(sample.diskTotalMb());
        metric.setDiskUsedMb(sample.diskUsedMb());
        metric.setDiskDetail(sample.diskDetail());
        metric.setLoad1m(sample.load1m());
        metric.setLoad5m(sample.load5m());
        metric.setLoad15m(sample.load15m());
        metric.setNetInKb(sample.netInKb());
        metric.setNetOutKb(sample.netOutKb());
        metricMapper.insert(metric);
        cacheLatest(serverId, new MetricLatest(sample.cpuUsage(), sample.memUsage(),
                sample.memTotalMb(), sample.memUsedMb(), sample.diskUsage(),
                sample.diskTotalMb(), sample.diskUsedMb(), collectTime));
    }

    public MetricLatest latest(Long serverId) {
        return latestOf(List.of(serverId)).get(serverId);
    }

    /** 批量取最新指标：先读 Redis，缺失的再回表 */
    public Map<Long, MetricLatest> latestOf(List<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, MetricLatest> result = new HashMap<>();
        List<Long> missing = new ArrayList<>();
        try {
            for (Long serverId : serverIds) {
                String json = redis.opsForValue().get(LATEST_KEY_PREFIX + serverId);
                MetricLatest latest = parseLatest(json);
                if (latest != null) {
                    result.put(serverId, latest);
                } else {
                    missing.add(serverId);
                }
            }
        } catch (Exception e) {
            // 缓存只是加速层：Redis 故障时回退查库，不能让列表/看板整体不可用
            log.warn("读取最新指标缓存失败，回退数据库：{}", e.getMessage());
            result.clear();
            missing.clear();
            missing.addAll(serverIds);
        }
        if (!missing.isEmpty()) {
            List<ServerMetric> rows = metricMapper.selectList(Wrappers.<ServerMetric>query()
                    .in("server_id", missing)
                    .inSql("id", "SELECT id FROM (SELECT id, ROW_NUMBER() OVER (PARTITION BY server_id"
                            + " ORDER BY collect_time DESC) rn FROM omp_server_metric"
                            + " WHERE deleted = 0 AND server_id IN (" + joinIds(missing) + ")) t WHERE rn = 1")
                    .orderByDesc("collect_time"));
            for (ServerMetric row : rows) {
                MetricLatest latest = toLatest(row);
                result.put(row.getServerId(), latest);
                cacheLatest(row.getServerId(), latest);
            }
        }
        return result;
    }

    /**
     * 指标曲线。1h 取原始值；24h、7d 取小时聚合，点太多时前端不好画。
     */
    public List<MetricPoint> series(Long serverId, String range) {
        LocalDateTime now = LocalDateTime.now();
        if ("24h".equalsIgnoreCase(range) || "7d".equalsIgnoreCase(range)) {
            int hours = "7d".equalsIgnoreCase(range) ? 24 * 7 : 24;
            List<ServerMetricHourly> rows = hourlyMapper.selectList(Wrappers.<ServerMetricHourly>lambdaQuery()
                    .eq(ServerMetricHourly::getServerId, serverId)
                    .ge(ServerMetricHourly::getStatHour, now.minusHours(hours))
                    .orderByAsc(ServerMetricHourly::getStatHour));
            List<MetricPoint> points = new ArrayList<>(rows.size());
            for (ServerMetricHourly row : rows) {
                points.add(new MetricPoint(row.getStatHour(), row.getCpuAvg(), row.getMemAvg(), row.getDiskAvg(),
                        row.getMemTotalMb(), decimalLong(row.getMemUsedAvg()),
                        row.getDiskTotalMb(), decimalLong(row.getDiskUsedAvg())));
            }
            return points;
        }
        List<ServerMetric> rows = metricMapper.selectList(Wrappers.<ServerMetric>lambdaQuery()
                .eq(ServerMetric::getServerId, serverId)
                .ge(ServerMetric::getCollectTime, now.minusHours(1))
                .orderByAsc(ServerMetric::getCollectTime));
        List<MetricPoint> points = new ArrayList<>(rows.size());
        for (ServerMetric row : rows) {
            points.add(new MetricPoint(row.getCollectTime(), row.getCpuUsage(), row.getMemUsage(), row.getDiskUsage(),
                    row.getMemTotalMb(), row.getMemUsedMb(), row.getDiskTotalMb(), row.getDiskUsedMb()));
        }
        return points;
    }

    /** 把某个小时内的原始值聚合成一行；同一小时重跑是更新而不是插入第二行 */
    public void aggregateHour(LocalDateTime hour) {
        List<ServerMetric> rows = metricMapper.selectList(Wrappers.<ServerMetric>lambdaQuery()
                .ge(ServerMetric::getCollectTime, hour)
                .lt(ServerMetric::getCollectTime, hour.plusHours(1))
                .orderByAsc(ServerMetric::getCollectTime));
        if (rows.isEmpty()) {
            return;
        }
        Map<Long, List<MetricSample>> byServer = new HashMap<>();
        for (ServerMetric row : rows) {
            byServer.computeIfAbsent(row.getServerId(), id -> new ArrayList<>()).add(toSample(row));
        }
        byServer.forEach((serverId, samples) -> {
            ServerMetricHourly hourly = HourlyAggregator.aggregate(serverId, hour, samples);
            if (hourly == null) {
                return;
            }
            ServerMetricHourly existing = hourlyMapper.selectOne(Wrappers.<ServerMetricHourly>lambdaQuery()
                    .eq(ServerMetricHourly::getServerId, serverId)
                    .eq(ServerMetricHourly::getStatHour, hour)
                    .last("LIMIT 1"));
            if (existing == null) {
                hourlyMapper.insert(hourly);
            } else {
                hourly.setId(existing.getId());
                hourlyMapper.updateById(hourly);
            }
        });
    }

    /** 原始值清理：每天 02:10 调用；按批物理删除 */
    public void cleanupRaw() {
        int days = sysConfigService.getInt(SysConfigKeys.METRIC_RAW_RETAIN_DAYS);
        LocalDateTime before = LocalDateTime.now().minusDays(days);
        int total = 0;
        int deleted;
        do {
            deleted = metricMapper.deleteBefore(before, DELETE_BATCH);
            total += Math.max(0, deleted);
        } while (deleted >= DELETE_BATCH);
        if (total > 0) {
            log.info("清理过期原始指标 {} 行（保留 {} 天）", total, days);
        }
    }

    /** 小时聚合清理：每天 02:20 调用；按批物理删除 */
    public void cleanupHourly() {
        int days = sysConfigService.getInt(SysConfigKeys.METRIC_AGG_RETAIN_DAYS);
        LocalDateTime before = LocalDateTime.now().minusDays(days);
        int total = 0;
        int deleted;
        do {
            deleted = hourlyMapper.deleteBefore(before, DELETE_BATCH);
            total += Math.max(0, deleted);
        } while (deleted >= DELETE_BATCH);
        if (total > 0) {
            log.info("清理过期聚合指标 {} 行（保留 {} 天）", total, days);
        }
    }

    private void cacheLatest(Long serverId, MetricLatest latest) {
        try {
            redis.opsForValue().set(LATEST_KEY_PREFIX + serverId,
                    objectMapper.writeValueAsString(latest), LATEST_TTL);
        } catch (Exception e) {
            log.warn("写入最新指标缓存失败 serverId={}：{}", serverId, e.getMessage());
        }
    }

    private MetricLatest parseLatest(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, MetricLatest.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static MetricLatest toLatest(ServerMetric row) {
        return new MetricLatest(row.getCpuUsage(), row.getMemUsage(), row.getMemTotalMb(), row.getMemUsedMb(),
                row.getDiskUsage(), row.getDiskTotalMb(), row.getDiskUsedMb(), row.getCollectTime());
    }

    private static MetricSample toSample(ServerMetric row) {
        return new MetricSample(row.getCpuUsage(), row.getMemUsage(), row.getMemTotalMb(), row.getMemUsedMb(),
                row.getDiskUsage(), row.getDiskTotalMb(), row.getDiskUsedMb(), row.getDiskDetail(),
                row.getLoad1m(), row.getLoad5m(), row.getLoad15m(), row.getNetInKb(), row.getNetOutKb());
    }

    private static Long decimalLong(BigDecimal value) {
        return value == null ? null : value.longValue();
    }

    private static String joinIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(ids.get(i));
        }
        return sb.toString();
    }

    /** 曲线上的一个点 */
    public record MetricPoint(LocalDateTime time, BigDecimal cpu, BigDecimal mem, BigDecimal disk,
                              Long memTotalMb, Long memUsedMb, Long diskTotalMb, Long diskUsedMb) {
    }
}
