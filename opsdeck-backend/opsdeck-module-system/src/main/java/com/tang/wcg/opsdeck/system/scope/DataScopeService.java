package com.tang.wcg.opsdeck.system.scope;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import com.tang.wcg.opsdeck.system.auth.UserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 从 SecurityContext 解析当前数据范围。业务 Service 统一通过它取条件。
 */
@Service
public class DataScopeService {

    public DataScope current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            throw new BizException(40100, "未登录或会话已失效");
        }
        return new DataScope(
                principal.getDepartmentId(),
                principal.getEnvironmentId(),
                principal.getDepartmentIds(),
                principal.isSuperAdmin()
        );
    }

    public void requireInScope(Long departmentId, Long environmentId) {
        if (!current().allows(departmentId, environmentId)) {
            throw new BizException(SystemErrorCode.CONTEXT_FORBIDDEN);
        }
    }
}