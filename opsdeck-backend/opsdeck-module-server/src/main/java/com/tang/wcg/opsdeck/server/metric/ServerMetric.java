package com.tang.wcg.opsdeck.server.metric;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务器指标原始值（表 opsdeck_server_metric，PRD FR-05）。保留 7 天。
 * disk_detail 是 JSON 文本（各挂载点明细），保持字符串形式由前端解析。
 */
@Getter
@Setter
@TableName("opsdeck_server_metric")
public class ServerMetric extends BaseEntity {

    private Long serverId;

    /** 采集时间 */
    private LocalDateTime collectTime;

    /** CPU 使用率 % */
    private BigDecimal cpuUsage;

    /** 内存使用率 % */
    private BigDecimal memUsage;

    /** 采集时的内存总量 MB（使用率的分母，随行存，扩容后历史不失真） */
    private Long memTotalMb;

    /** 内存已用 MB */
    private Long memUsedMb;

    /** 使用率最高的挂载点 % */
    private BigDecimal diskUsage;

    /** 该挂载点的总量 MB */
    private Long diskTotalMb;

    /** 该挂载点的已用 MB */
    private Long diskUsedMb;

    /** 各挂载点明细，JSON 文本 */
    private String diskDetail;

    // 字段名里带数字，MyBatis-Plus 的驼峰转下划线不会插下划线（load1m → load1m），
    // 所以这里显式写列名，避免与表里的 load_1m / load_5m / load_15m 对不上
    @TableField("load_1m")
    private BigDecimal load1m;

    @TableField("load_5m")
    private BigDecimal load5m;

    @TableField("load_15m")
    private BigDecimal load15m;

    /** 入流量 KB/s（可以项） */
    private Long netInKb;

    /** 出流量 KB/s（可以项） */
    private Long netOutKb;
}
