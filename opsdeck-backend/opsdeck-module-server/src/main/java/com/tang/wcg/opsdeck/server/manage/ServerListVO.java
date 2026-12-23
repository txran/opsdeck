package com.tang.wcg.opsdeck.server.manage;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务器列表项。不含任何凭证。
 * 最新指标、默认 JDK 与实例数由 ServerService 填充（指标走 Redis 缓存）。
 */
@Data
public class ServerListVO {

    /** 雪花 ID，序列化为字符串，避免 JavaScript 精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String serverName;
    private String hostIp;
    private ServerType serverType;
    private AccessType accessType;
    private Integer accessPort;
    private OnlineStatus onlineStatus;
    private String cpuArch;
    private String osName;
    private String installRoot;
    /** 实例安装目录是否已配置；未配置的服务器不能用于部署 */
    private Boolean installRootConfigured;
    /** 服务端口池起止端口，仅 APP 有效 */
    private Integer servicePortStart;
    private Integer servicePortEnd;
    private String repoRoot;
    private Integer defaultJdkMajor;
    private String agentVersion;

    /** 该服务器上的实例总数与运行中数（来自服务模块的统计扩展点） */
    private Long instanceCount;
    private Long runningCount;

    /** 最新一条指标（列表页直接展示，不回查明细表） */
    private BigDecimal cpuUsage;
    private BigDecimal memUsage;
    private Long memTotalMb;
    private Long memUsedMb;
    private BigDecimal diskUsage;
    private Long diskTotalMb;
    private Long diskUsedMb;

    private LocalDateTime createTime;
}
