package com.tang.wcg.omp.server.metric;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.server.agent.AgentMetricPayload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 指标读写（PRD FR-05）。原始值保留 7 天，小时聚合保留 90 天。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MetricService {

    private final ServerMetricMapper metricMapper;
    private final ServerMetricHourlyMapper hourlyMapper;
    private final OmpProperties properties;

    /** 写入一条原始指标，SSH 采集与 Agent 心跳共用 */
    public void record(Long serverId, MetricSample sample) {
        record(serverId, sample.cpuUsage(), sample.memUsage(), sample.diskUsage(), sample.diskDetail(),
                sample.load1m(), sample.load5m(), sample.load15m(), null, null);
    }

    /** 写入一条原始指标（Agent 上报） */
    public void record(Long serverId, AgentMetricPayload payload) {
        if (payload == null) {
            return;
        }
        record(serverId, payload.cpuUsage(), payload.memUsage(), payload.diskUsage(), payload.diskDetail(),
                payload.load1m(), payload.load5m(), payload.load15m(), payload.netInKb(), payload.netOutKb());
    }

    private void record(Long serverId, BigDecimal cpu, BigDecimal mem, BigDecimal disk, String diskDetail,
                        BigDecimal load1m, BigDecimal load5m, BigDecimal load15m, Long netIn, Long netOut) {
        ServerMetric metric = new ServerMetric();
        metric.setServerId(serverId);
        metric.setCollectTime(LocalDateTime.now().withNano(0));
        metric.setCpuUsage(cpu);
        metric.setMemUsage(mem);
        metric.setDiskUsage(disk);
        metric.setDiskDetail(diskDetail);
        metric.setLoad1m(load1m);
        metric.setLoad5m(load5m);
        metric.setLoad15m(load15m);
        metric.setNetInKb(netIn);
        metric.setNetOutKb(netOut);
        metricMapper.insert(metric);
    }

    /** 最新一条指标，用于列表页与详情页头部 */
    public ServerMetric latest(Long serverId) {
        List<ServerMetric> list = metricMapper.selectList(Wrappers.<ServerMetric>lambdaQuery()
                .eq(ServerMetric::getServerId, serverId)
                .orderByDesc(ServerMetric::getCollectTime)
                .last("LIMIT 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 批量取最新指标，列表页一次查完，避免 N 次查询 */
    public List<ServerMetric> latestOf(List<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Collections.emptyList();
        }
        // 用窗口函数取每台服务器最新一行，避免逐台查询
        return metricMapper.selectList(Wrappers.<ServerMetric>query()
                .in("server_id", serverIds)
                .inSql("id", "SELECT id FROM (SELECT id, ROW_NUMBER() OVER (PARTITION BY server_id"
                        + " ORDER BY collect_time DESC) rn FROM omp_server_metric"
                        + " WHERE deleted = 0 AND server_id IN (" + joinIds(serverIds) + ")) t WHERE rn = 1")
                .orderByDesc("collect_time"));
    }

    /**
     * 指标曲线。1h 取原始值；24h、7d 取小时聚合，点太多时前端不好画，也不必要。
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
                points.add(new MetricPoint(row.getStatHour(), row.getCpuAvg(), row.getMemAvg(), row.getDiskAvg()));
            }
            return points;
        }
        List<ServerMetric> rows = metricMapper.selectList(Wrappers.<ServerMetric>lambdaQuery()
                .eq(ServerMetric::getServerId, serverId)
                .ge(ServerMetric::getCollectTime, now.minusHours(1))
                .orderByAsc(ServerMetric::getCollectTime));
        List<MetricPoint> points = new ArrayList<>(rows.size());
        for (ServerMetric row : rows) {
            points.add(new MetricPoint(row.getCollectTime(), row.getCpuUsage(), row.getMemUsage(), row.getDiskUsage()));
        }
        return points;
    }

    /** 把某个小时内的原始值聚合成一行；没有样本时跳过 */
    public void aggregateHour(LocalDateTime hour) {
        List<ServerMetric> rows = metricMapper.selectList(Wrappers.<ServerMetric>lambdaQuery()
                .ge(ServerMetric::getCollectTime, hour)
                .lt(ServerMetric::getCollectTime, hour.plusHours(1)));
        if (rows.isEmpty()) {
            return;
        }
        var byServer = rows.stream().collect(java.util.stream.Collectors.groupingBy(ServerMetric::getServerId));
        byServer.forEach((serverId, values) -> {
            ServerMetricHourly hourly = new ServerMetricHourly();
            hourly.setServerId(serverId);
            hourly.setStatHour(hour);
            hourly.setCpuAvg(avg(values.stream().map(ServerMetric::getCpuUsage).toList()));
            hourly.setCpuMax(max(values.stream().map(ServerMetric::getCpuUsage).toList()));
            hourly.setMemAvg(avg(values.stream().map(ServerMetric::getMemUsage).toList()));
            hourly.setMemMax(max(values.stream().map(ServerMetric::getMemUsage).toList()));
            hourly.setDiskAvg(avg(values.stream().map(ServerMetric::getDiskUsage).toList()));
            hourly.setDiskMax(max(values.stream().map(ServerMetric::getDiskUsage).toList()));
            hourly.setSampleCount(values.size());
            hourlyMapper.insert(hourly);
        });
    }

    /** 清理过期指标：原始值超过保留天数、小时聚合超过聚合保留天数 */
    public void cleanup() {
        LocalDateTime rawBefore = LocalDateTime.now().minusDays(properties.getMetric().getRetainDays());
        LocalDateTime hourlyBefore = LocalDateTime.now().minusDays(properties.getMetric().getAggregateRetainDays());
        int raw = metricMapper.delete(Wrappers.<ServerMetric>lambdaQuery().lt(ServerMetric::getCollectTime, rawBefore));
        int hourly = hourlyMapper.delete(Wrappers.<ServerMetricHourly>lambdaQuery()
                .lt(ServerMetricHourly::getStatHour, hourlyBefore));
        if (raw > 0 || hourly > 0) {
            log.info("清理过期指标：原始 {} 行，小时聚合 {} 行", raw, hourly);
        }
    }

    private static BigDecimal avg(List<BigDecimal> values) {
        List<BigDecimal> valid = values.stream().filter(java.util.Objects::nonNull).toList();
        if (valid.isEmpty()) {
            return null;
        }
        BigDecimal sum = valid.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(valid.size()), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal max(List<BigDecimal> values) {
        return values.stream().filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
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
    public record MetricPoint(LocalDateTime time, BigDecimal cpu, BigDecimal mem, BigDecimal disk) {
    }
}
