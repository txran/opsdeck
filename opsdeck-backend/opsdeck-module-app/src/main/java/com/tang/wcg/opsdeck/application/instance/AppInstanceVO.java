package com.tang.wcg.opsdeck.application.instance;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 实例列表与详情共用的返回对象。带上服务名与服务器名，前端不必再查两次。
 */
@Data
public class AppInstanceVO {

    private Long id;
    private Long serviceId;
    private String serviceCode;
    private String serviceName;

    private Long serverId;
    private String serverName;
    private String hostIp;

    private Long versionId;
    private String versionNo;

    private Integer port;
    private Integer pid;
    private String instStatus;
    private String jdkPath;
    private String startCmd;
    private String jvmArgs;
    private String progArgs;
    private String envJson;
    private String installDir;
    private LocalDateTime startTime;
    private Integer pidMemMb;
    private String sourceType;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
