package com.tang.wcg.opsdeck.application.version;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本列表项。displayVersion 形如 1.2.0#2，供页面展示。
 */
@Data
public class AppVersionVO {

    private Long id;
    private Long serviceId;
    private String versionNo;
    private Integer buildNo;
    private String displayVersion;
    private String fileName;
    private Long fileSize;
    private String fileMd5;
    private Long storageServerId;
    private String changeNote;
    private Boolean enabled;
    private LocalDateTime uploadTime;
    private LocalDateTime createTime;
}
