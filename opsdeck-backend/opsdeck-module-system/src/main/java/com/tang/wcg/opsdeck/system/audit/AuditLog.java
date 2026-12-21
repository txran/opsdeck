package com.tang.wcg.opsdeck.system.audit;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 操作台账（表 opsdeck_audit_log）。追加型，不更新、不逻辑删除，按 90 天物理清理。
 */
@Getter
@Setter
@TableName("opsdeck_audit_log")
public class AuditLog {

    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String traceId;
    private Long userId;
    private String username;
    private Long departmentId;
    private String departmentName;
    private Long environmentId;
    private String environmentName;
    private String requestMethod;
    private String requestUri;
    private String queryString;
    private String requestBody;
    private Integer httpStatus;
    private Integer businessCode;
    private Long durationMs;
    private String clientIp;
    private String userAgent;
    private Boolean success;
    private String errorMsg;
    private LocalDateTime requestTime;
    private LocalDateTime createTime;
}