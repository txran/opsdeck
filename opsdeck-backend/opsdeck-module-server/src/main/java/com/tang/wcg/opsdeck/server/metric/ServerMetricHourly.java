package com.tang.wcg.opsdeck.server.metric;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务器指标小时聚合（表 opsdeck_server_metric_hourly）。保留 90 天。
 */
@Getter
@Setter
@TableName("opsdeck_server_metric_hourly")
public class ServerMetricHourly extends BaseEntity {

    private Long serverId;

    /** 统计小时（整点） */
    private LocalDateTime statHour;

    private BigDecimal cpuAvg;
    private BigDecimal cpuMax;
    private BigDecimal memAvg;
    private BigDecimal memMax;

    /** 内存总量 MB：取该小时最后一个样本，不做平均（总量是阶跃值） */
    private Long memTotalMb;
    private BigDecimal memUsedAvg;
    private BigDecimal memUsedMax;

    private BigDecimal diskAvg;
    private BigDecimal diskMax;

    /** 磁盘总量 MB：取该小时最后一个样本 */
    private Long diskTotalMb;
    private BigDecimal diskUsedAvg;
    private BigDecimal diskUsedMax;

    /** 样本数；0 表示数据缺失，聚合时跳过 */
    private Integer sampleCount;
}
