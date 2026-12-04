package com.tang.wcg.omp.application.version;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 服务版本（表 omp_app_version，PRD FR-08）。
 * 一个版本对应一个上传的 jar；版本不可覆盖，需新版本替换。启动配置不在版本上保存。
 */
@Getter
@Setter
@TableName("omp_app_version")
public class AppVersion extends BaseEntity {

    private Long appId;

    /** 同一服务内唯一 */
    private String versionNo;

    /** 原始文件名，仅用于展示 */
    private String fileName;

    /** 平台存储相对路径（相对于 .work/storage），实际存储路径由平台生成 */
    private String filePath;

    /** 文件大小（字节） */
    private Long fileSize;

    /** 文件 MD5，分发时校验 */
    private String fileMd5;

    private String changeNote;

    /** 1 启用 0 禁用。禁用后不可用于新部署，不影响已运行实例 */
    private Boolean enabled;

    /** 上传完成时间 */
    private LocalDateTime uploadTime;
}
