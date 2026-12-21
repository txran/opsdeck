package com.tang.wcg.opsdeck.system.auth;

import com.tang.wcg.opsdeck.system.permission.MenuVO;

import java.util.List;
import java.util.Set;

/**
 * /api/auth/me 返回：用户、当前上下文、授权范围、权限码、菜单树。
 */
public record MeVO(
        Long userId,
        String username,
        String displayName,
        ScopeOption currentScope,
        List<ScopeOption> scopes,
        Set<String> permissions,
        List<MenuVO> menus,
        boolean mustChangePassword
) {
}