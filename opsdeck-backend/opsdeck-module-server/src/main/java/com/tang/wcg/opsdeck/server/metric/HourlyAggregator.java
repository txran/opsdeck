package com.tang.wcg.opsdeck.server.metric;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 小时聚合（技术设计 6.4）。纯计算，便于测试。
 * <p>
 * 总量取该小时「最后一个非空样本」：总量是阶跃值，跨扩容小时求平均会得到从未存在过的容量。
 * 使用率与已用量存平均与峰值；没有样本返回 null（由调用方跳过）。
 */
public final class HourlyAggregator {

    private HourlyAggregator() {
    }

    public static ServerMetricHourly aggregate(Long serverId, LocalDateTime statHour, List<MetricSample> samples) {
        if (samples == null || samples.isEmpty()) {
            return null;
        }
        ServerMetricHourly hourly = new ServerMetricHourly();
        hourly.setServerId(serverId);
        hourly.setStatHour(statHour);
        hourly.setSampleCount(samples.size());

        hourly.setCpuAvg(avg(samples, MetricSample::cpuUsage));
        hourly.setCpuMax(max(samples, MetricSample::cpuUsage));
        hourly.setMemAvg(avg(samples, MetricSample::memUsage));
        hourly.setMemMax(max(samples, MetricSample::memUsage));
        hourly.setMemTotalMb(lastLong(samples, MetricSample::memTotalMb));
        hourly.setMemUsedAvg(avgLong(samples, MetricSample::memUsedMb));
        hourly.setMemUsedMax(maxLong(samples, MetricSample::memUsedMb));

        hourly.setDiskAvg(avg(samples, MetricSample::diskUsage));
        hourly.setDiskMax(max(samples, MetricSample::diskUsage));
        hourly.setDiskTotalMb(lastLong(samples, MetricSample::diskTotalMb));
        hourly.setDiskUsedAvg(avgLong(samples, MetricSample::diskUsedMb));
        hourly.setDiskUsedMax(maxLong(samples, MetricSample::diskUsedMb));
        return hourly;
    }

    private static BigDecimal avg(List<MetricSample> samples, Function<MetricSample, BigDecimal> getter) {
        List<BigDecimal> valid = samples.stream().map(getter).filter(Objects::nonNull).toList();
        if (valid.isEmpty()) {
            return null;
        }
        BigDecimal sum = valid.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(valid.size()), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal max(List<MetricSample> samples, Function<MetricSample, BigDecimal> getter) {
        return samples.stream().map(getter).filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
    }

    private static BigDecimal avgLong(List<MetricSample> samples, Function<MetricSample, Long> getter) {
        List<Long> valid = samples.stream().map(getter).filter(Objects::nonNull).toList();
        if (valid.isEmpty()) {
            return null;
        }
        long sum = valid.stream().mapToLong(Long::longValue).sum();
        return BigDecimal.valueOf(sum)
                .divide(BigDecimal.valueOf(valid.size()), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal maxLong(List<MetricSample> samples, Function<MetricSample, Long> getter) {
        Long max = samples.stream().map(getter).filter(Objects::nonNull).max(Long::compareTo).orElse(null);
        return max == null ? null : BigDecimal.valueOf(max);
    }

    /** 该小时内最后一个非空值 */
    private static Long lastLong(List<MetricSample> samples, Function<MetricSample, Long> getter) {
        Long last = null;
        for (MetricSample sample : samples) {
            Long value = getter.apply(sample);
            if (value != null) {
                last = value;
            }
        }
        return last;
    }
}
