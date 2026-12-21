package com.tang.wcg.opsdeck.web.system;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.system.audit.AuditLog;
import com.tang.wcg.opsdeck.system.audit.AuditLogQuery;
import com.tang.wcg.opsdeck.system.audit.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作台账查询，仅超级管理员可访问。
 */
@RestController
@RequestMapping("/api/system/audit")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AuditController {

    private final AuditLogService auditLogService;

    @GetMapping("/page")
    public Result<PageResult<AuditLog>> page(AuditLogQuery query) {
        IPage<AuditLog> page = auditLogService.page(query);
        return Result.ok(PageResult.of(page, page.getRecords()));
    }

    @GetMapping("/detail")
    public Result<AuditLog> detail(@RequestParam Long id) {
        return Result.ok(auditLogService.getById(id));
    }
}