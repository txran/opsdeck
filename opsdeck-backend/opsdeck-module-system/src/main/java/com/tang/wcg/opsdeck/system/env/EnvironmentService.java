package com.tang.wcg.opsdeck.system.env;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import com.tang.wcg.opsdeck.system.dept.Department;
import com.tang.wcg.opsdeck.system.dept.DepartmentService;
import com.tang.wcg.opsdeck.system.scope.UserScope;
import com.tang.wcg.opsdeck.system.scope.UserScopeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 环境管理。环境归属部门；父部门可选择子树内环境；每个部门至少保留一个环境。
 */
@Service
@RequiredArgsConstructor
public class EnvironmentService {

    private final EnvironmentMapper envMapper;
    private final DepartmentService departmentService;
    private final UserScopeMapper userScopeMapper;
    private final List<EnvironmentReferenceChecker> referenceCheckers;

    public List<Environment> listAll() {
        return envMapper.selectList(Wrappers.<Environment>lambdaQuery()
                .orderByAsc(Environment::getDepartmentId)
                .orderByAsc(Environment::getSort)
                .orderByAsc(Environment::getId));
    }

    public List<Environment> listByDepartment(Long departmentId) {
        return envMapper.selectList(Wrappers.<Environment>lambdaQuery()
                .eq(Environment::getDepartmentId, departmentId)
                .orderByAsc(Environment::getSort)
                .orderByAsc(Environment::getId));
    }

    public Environment create(EnvCreateRequest request) {
        departmentService.getByIdOrThrow(request.departmentId());
        String code = request.envCode().trim();
        String name = request.envName().trim();
        if (exists(envMapper.selectCount(Wrappers.<Environment>lambdaQuery()
                .eq(Environment::getDepartmentId, request.departmentId())
                .eq(Environment::getEnvCode, code)))) {
            throw new BizException(SystemErrorCode.ENV_CODE_EXISTS);
        }
        if (exists(envMapper.selectCount(Wrappers.<Environment>lambdaQuery()
                .eq(Environment::getDepartmentId, request.departmentId())
                .eq(Environment::getEnvName, name)))) {
            throw new BizException(SystemErrorCode.ENV_CODE_EXISTS);
        }
        Environment env = new Environment();
        env.setDepartmentId(request.departmentId());
        env.setEnvCode(code);
        env.setEnvName(name);
        env.setSort(request.sort() == null ? 0 : request.sort());
        env.setStatus(EnabledStatus.ENABLED);
        envMapper.insert(env);
        return env;
    }

    public void update(EnvUpdateRequest request) {
        Environment env = getByIdOrThrow(request.id());
        String name = request.envName().trim();
        if (exists(envMapper.selectCount(Wrappers.<Environment>lambdaQuery()
                .eq(Environment::getDepartmentId, env.getDepartmentId())
                .eq(Environment::getEnvName, name)
                .ne(Environment::getId, request.id())))) {
            throw new BizException(SystemErrorCode.ENV_CODE_EXISTS);
        }
        env.setEnvName(name);
        env.setSort(request.sort() == null ? 0 : request.sort());
        envMapper.updateById(env);
    }

    @Transactional
    public void delete(Long id) {
        Environment env = getByIdOrThrow(id);
        if (countInDepartment(env.getDepartmentId(), null) <= 1) {
            throw new BizException(SystemErrorCode.ENV_LAST);
        }
        if (exists(userScopeMapper.selectCount(Wrappers.<UserScope>lambdaQuery()
                .eq(UserScope::getEnvironmentId, id)))) {
            throw new BizException(SystemErrorCode.ENV_HAS_REFERENCES);
        }
        for (EnvironmentReferenceChecker checker : referenceCheckers) {
            if (checker.hasEnvironmentReferences(id)) {
                throw new BizException(SystemErrorCode.ENV_HAS_REFERENCES);
            }
        }
        envMapper.deleteById(id);
    }

    public void setStatus(Long id, boolean enabled) {
        Environment env = getByIdOrThrow(id);
        if (!enabled && countInDepartment(env.getDepartmentId(), EnabledStatus.ENABLED) <= 1) {
            throw new BizException(SystemErrorCode.ENV_LAST);
        }
        env.setStatus(enabled ? EnabledStatus.ENABLED : EnabledStatus.DISABLED);
        envMapper.updateById(env);
    }

    public Environment getByIdOrThrow(Long id) {
        Environment env = id == null ? null : envMapper.selectById(id);
        if (env == null) {
            throw BizException.paramError("环境不存在");
        }
        return env;
    }

    /** 校验（部门, 环境）组合：部门必须启用，环境必须属于该部门子树且启用 */
    public void validateScopePair(Long departmentId, Long environmentId) {
        Department dept = departmentService.getByIdOrThrow(departmentId);
        Environment env = getByIdOrThrow(environmentId);
        Set<Long> subtree = departmentService.subtreeIds(departmentId);
        if (dept.getStatus() != EnabledStatus.ENABLED
                || !subtree.contains(env.getDepartmentId())
                || env.getStatus() != EnabledStatus.ENABLED) {
            throw new BizException(SystemErrorCode.AUTH_SCOPE_INVALID);
        }
    }

    private long countInDepartment(Long departmentId, EnabledStatus status) {
        Long count = envMapper.selectCount(Wrappers.<Environment>lambdaQuery()
                .eq(Environment::getDepartmentId, departmentId)
                .eq(status != null, Environment::getStatus, status));
        return count == null ? 0 : count;
    }

    private boolean exists(Long count) {
        return count != null && count > 0;
    }
}