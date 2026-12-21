package com.tang.wcg.opsdeck.application.version;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 服务版本库（表 opsdeck_service_version，PRD FR-08）。
 * <p>
 * 同一 version_no 可多次上传，用 build_no 区分；实例只指向其中一份。
 * 启动配置不在版本上保存。
 */
@Getter
@Setter
@TableName("opsdeck_service_version")
public class AppVersion extends BaseEntity {

    /** 归属部门（冗余自服务） */
    private Long departmentId;

    /** 归属环境（冗余自服务） */
    private Long environmentId;

    private Long serviceId;

    /** 版本号，如 1.2.0 */
    private String versionNo;

    /** 小版本号：同一版本号的第 N 次上传，从 1 自增 */
    private Integer buildNo;

    /** 原始文件名，仅用于展示 */
    private String fileName;

    /** 相对存储根的路径：{service_code}/{service_code}-{version_no}-{build_no}.jar */
    private String filePath;

    /** jar 所在版本库服务器 ID；NULL 表示平台本机 .work/storage */
    private Long storageServerId;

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
