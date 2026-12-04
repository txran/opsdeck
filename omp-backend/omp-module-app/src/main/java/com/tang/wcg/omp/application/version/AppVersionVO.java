package com.tang.wcg.omp.application.version;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本列表返回对象。不返回平台存储路径，避免暴露内部目录结构。
 */
@Data
public class AppVersionVO {

    private Long id;
    private Long appId;
    private String versionNo;
    private String fileName;
    private Long fileSize;
    private String fileMd5;
    private String changeNote;
    private Boolean enabled;
    private LocalDateTime uploadTime;
    private LocalDateTime createTime;
}
