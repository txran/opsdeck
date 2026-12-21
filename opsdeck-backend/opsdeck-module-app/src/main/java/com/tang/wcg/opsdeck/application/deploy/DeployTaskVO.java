package com.tang.wcg.opsdeck.application.deploy;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 部署任务详情，含逐实例步骤与日志（技术设计 8.4 GET /api/deploy/detail）。
 */
@Data
public class DeployTaskVO {

    private Long id;
    private String taskNo;
    private Long serviceId;
    private String serviceCode;
    private String serviceName;
    private Long versionId;
    private String versionNo;
    private String taskType;
    private String taskStatus;
    private Integer totalCount;
    private Integer successCount;
    private Integer failCount;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime createTime;

    private List<Item> items;

    /** 单个实例的执行情况 */
    @Data
    public static class Item {
        private Long id;
        private Long instanceId;
        private Long serverId;
        private String serverName;
        private String hostIp;
        private Integer port;
        private String itemStatus;
        private String currentStep;
        private String stepLog;
        private String errorMsg;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
    }
}
