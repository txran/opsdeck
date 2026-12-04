package com.tang.wcg.omp.application.app;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务列表与详情共用的返回对象。
 */
@Data
public class AppVO {

    private Long id;
    private String appCode;
    private String appName;
    private String description;
    private String groupName;
    private Integer defaultPort;
    private String startCmdTemplate;
    private String defaultJvmArgs;
    private String defaultProgArgs;
    private String envJson;
    private String tags;

    /** 版本数、实例总数、运行中实例数，列表页展示用 */
    private Long versionCount;
    private Long instanceCount;
    private Long runningCount;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
