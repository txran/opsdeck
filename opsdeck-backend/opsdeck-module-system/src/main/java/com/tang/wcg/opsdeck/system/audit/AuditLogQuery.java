package com.tang.wcg.opsdeck.system.audit;

import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 台账查询条件。all=true 时由超管跨部门/环境查询。
 */
@Getter
@Setter
public class AuditLogQuery {

    private String username;
    private String requestUri;
    private Boolean success;
    private Long departmentId;
    private Long environmentId;
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;
    private boolean all;
    private int pageNum = 1;
    private int pageSize = 20;
}