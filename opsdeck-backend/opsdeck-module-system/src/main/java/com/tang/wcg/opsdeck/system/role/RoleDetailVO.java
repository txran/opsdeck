package com.tang.wcg.opsdeck.system.role;

import java.util.List;

/**
 * 角色详情：角色信息 + 已分配的权限 ID。
 */
public record RoleDetailVO(Role role, List<Long> permissionIds) {
}