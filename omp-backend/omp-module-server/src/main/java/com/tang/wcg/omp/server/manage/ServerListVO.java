package com.tang.wcg.omp.server.manage;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务器列表项。不含任何凭证。
 * 指标、默认 JDK 版本、实例数在 M2 接入后补充。
 */
@Data
public class ServerListVO {

    /** 雪花 ID，序列化为字符串，避免 JavaScript 精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String serverName;
    private String hostIp;
    private AccessType accessType;
    private OnlineStatus onlineStatus;
    private String cpuArch;
    private String osName;
    private String installRoot;
    /** 实例安装目录是否已配置；未配置的服务器不能用于部署 */
    private Boolean installRootConfigured;
    private String groupName;
    private String tags;
    private LocalDateTime createTime;
}
