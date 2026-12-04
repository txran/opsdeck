package com.tang.wcg.omp.server.metric;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务器指标小时聚合（表 omp_server_metric_hourly）。保留 90 天。
 */
@Getter
@Setter
@TableName("omp_server_metric_hourly")
public class ServerMetricHourly extends BaseEntity {

    private Long serverId;

    /** 统计小时（整点） */
    private LocalDateTime statHour;

    private BigDecimal cpuAvg;
    private BigDecimal cpuMax;
    private BigDecimal memAvg;
    private BigDecimal memMax;
    private BigDecimal diskAvg;
    private BigDecimal diskMax;

    /** 样本数 */
    private Integer sampleCount;
}
