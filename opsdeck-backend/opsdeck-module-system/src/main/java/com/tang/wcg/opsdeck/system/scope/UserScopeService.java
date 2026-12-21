package com.tang.wcg.opsdeck.system.scope;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.system.env.EnvironmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * 用户授权范围。登录/切换上下文只能从这些（部门, 环境）对里选。
 */
@Service
@RequiredArgsConstructor
public class UserScopeService {

    private final UserScopeMapper scopeMapper;
    private final EnvironmentService environmentService;

    @Transactional
    public void replaceScopes(Long userId, List<ScopePair> scopes) {
        if (scopes == null) {
            return;
        }
        LinkedHashSet<ScopePair> unique = new LinkedHashSet<>(scopes);
        for (ScopePair pair : unique) {
            environmentService.validateScopePair(pair.departmentId(), pair.environmentId());
        }
        scopeMapper.delete(Wrappers.<UserScope>lambdaQuery().eq(UserScope::getUserId, userId));
        for (ScopePair pair : unique) {
            UserScope scope = new UserScope();
            scope.setUserId(userId);
            scope.setDepartmentId(pair.departmentId());
            scope.setEnvironmentId(pair.environmentId());
            scopeMapper.insert(scope);
        }
    }

    public void removeScopes(Long userId) {
        scopeMapper.delete(Wrappers.<UserScope>lambdaQuery().eq(UserScope::getUserId, userId));
    }

    public List<ScopePair> scopesOf(Long userId) {
        return scopeMapper.selectList(Wrappers.<UserScope>lambdaQuery()
                        .eq(UserScope::getUserId, userId)
                        .orderByAsc(UserScope::getDepartmentId)
                        .orderByAsc(UserScope::getEnvironmentId))
                .stream()
                .map(scope -> new ScopePair(scope.getDepartmentId(), scope.getEnvironmentId()))
                .toList();
    }

    public boolean hasScope(Long userId, Long departmentId, Long environmentId) {
        Long count = scopeMapper.selectCount(Wrappers.<UserScope>lambdaQuery()
                .eq(UserScope::getUserId, userId)
                .eq(UserScope::getDepartmentId, departmentId)
                .eq(UserScope::getEnvironmentId, environmentId));
        return count != null && count > 0;
    }
}