package com.tang.wcg.opsdeck.system.permission;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 权限管理页面只允许改显示名称、排序、图标；编码/路由/类型只读。
 */
public record PermissionUpdateRequest(
        @NotNull Long id,
        @NotBlank @Size(max = 128) String permName,
        Integer sort,
        @Size(max = 64) String icon
) {
}