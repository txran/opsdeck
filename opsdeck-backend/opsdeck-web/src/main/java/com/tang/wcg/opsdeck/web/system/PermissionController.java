package com.tang.wcg.opsdeck.web.system;

import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.system.permission.PermissionService;
import com.tang.wcg.opsdeck.system.permission.PermissionUpdateRequest;
import com.tang.wcg.opsdeck.system.permission.PermissionVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 权限树，仅超级管理员可查看；页面只允许改显示名称/排序/图标。
 */
@RestController
@RequestMapping("/api/system/permission")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PermissionController {

    private final PermissionService permissionService;

    @GetMapping("/tree")
    public Result<List<PermissionVO>> tree() {
        return Result.ok(permissionService.tree());
    }

    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody PermissionUpdateRequest request) {
        permissionService.updateDisplay(request);
        return Result.ok();
    }
}