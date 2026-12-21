package com.tang.wcg.opsdeck.system.auth;

import java.util.Set;

/**
 * 短令牌在 Redis 中保存的用户与当前范围快照。
 */
public record ShortTokenData(
        Long userId,
        String username,
        String displayName,
        Long departmentId,
        Long environmentId,
        Set<Long> departmentIds,
        boolean superAdmin,
        boolean mustChangePassword,
        Set<String> permissions
) {

    public static ShortTokenData from(UserPrincipal principal) {
        return new ShortTokenData(
                principal.getUserId(),
                principal.getUsername(),
                principal.getDisplayName(),
                principal.getDepartmentId(),
                principal.getEnvironmentId(),
                principal.getDepartmentIds(),
                principal.isSuperAdmin(),
                principal.isMustChangePassword(),
                principal.getPermissions()
        );
    }

    public UserPrincipal toPrincipal() {
        return new UserPrincipal(userId, username, displayName, departmentId, environmentId,
                departmentIds, superAdmin, mustChangePassword, permissions);
    }
}
