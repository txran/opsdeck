package com.tang.wcg.opsdeck.system.role;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import com.tang.wcg.opsdeck.system.permission.Permission;
import com.tang.wcg.opsdeck.system.permission.PermissionMapper;
import com.tang.wcg.opsdeck.system.user.UserRole;
import com.tang.wcg.opsdeck.system.user.UserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 角色管理。角色全局生效；内置 SUPER_ADMIN 不可删除、不可改编码、不可禁用。
 */
@Service
@RequiredArgsConstructor
public class RoleService {

    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final RolePermissionMapper rolePermissionMapper;
    private final PermissionMapper permissionMapper;

    public Role create(RoleCreateRequest request) {
        String code = request.roleCode().trim();
        String name = request.roleName().trim();
        if (exists(roleMapper.selectCount(Wrappers.<Role>lambdaQuery()
                .eq(Role::getRoleCode, code)))) {
            throw new BizException(SystemErrorCode.ROLE_CODE_EXISTS);
        }
        if (exists(roleMapper.selectCount(Wrappers.<Role>lambdaQuery()
                .eq(Role::getRoleName, name)))) {
            throw BizException.paramError("角色名称已存在");
        }
        Role role = new Role();
        role.setRoleCode(code);
        role.setRoleName(name);
        role.setRoleDesc(request.roleDesc());
        role.setBuiltIn(false);
        role.setSort(request.sort() == null ? 0 : request.sort());
        role.setStatus(EnabledStatus.ENABLED);
        roleMapper.insert(role);
        return role;
    }

    public void update(RoleUpdateRequest request) {
        Role role = getByIdOrThrow(request.id());
        String name = request.roleName().trim();
        if (exists(roleMapper.selectCount(Wrappers.<Role>lambdaQuery()
                .eq(Role::getRoleName, name)
                .ne(Role::getId, request.id())))) {
            throw BizException.paramError("角色名称已存在");
        }
        role.setRoleName(name);
        role.setRoleDesc(request.roleDesc());
        role.setSort(request.sort() == null ? 0 : request.sort());
        roleMapper.updateById(role);
    }

    @Transactional
    public void delete(Long id) {
        Role role = getByIdOrThrow(id);
        if (Boolean.TRUE.equals(role.getBuiltIn())) {
            throw BizException.paramError("内置角色不能删除");
        }
        if (exists(userRoleMapper.selectCount(Wrappers.<UserRole>lambdaQuery()
                .eq(UserRole::getRoleId, id)))) {
            throw new BizException(SystemErrorCode.ROLE_HAS_USERS);
        }
        roleMapper.deleteById(id);
        rolePermissionMapper.delete(Wrappers.<RolePermission>lambdaQuery()
                .eq(RolePermission::getRoleId, id));
    }

    public void setStatus(Long id, boolean enabled) {
        Role role = getByIdOrThrow(id);
        if (!enabled && Boolean.TRUE.equals(role.getBuiltIn())) {
            throw BizException.paramError("内置角色不能禁用");
        }
        role.setStatus(enabled ? EnabledStatus.ENABLED : EnabledStatus.DISABLED);
        roleMapper.updateById(role);
    }

    @Transactional
    public void updatePermissions(RolePermissionUpdateRequest request) {
        getByIdOrThrow(request.roleId());
        Set<Long> ids = request.permissionIds() == null
                ? Set.of()
                : new LinkedHashSet<>(request.permissionIds());
        if (!ids.isEmpty()) {
            List<Permission> permissions = permissionMapper.selectBatchIds(ids);
            if (permissions.size() != ids.size()) {
                throw BizException.paramError("权限不存在");
            }
        }
        rolePermissionMapper.delete(Wrappers.<RolePermission>lambdaQuery()
                .eq(RolePermission::getRoleId, request.roleId()));
        for (Long permissionId : ids) {
            RolePermission relation = new RolePermission();
            relation.setRoleId(request.roleId());
            relation.setPermissionId(permissionId);
            rolePermissionMapper.insert(relation);
        }
    }

    public List<Long> permissionIdsOf(Long roleId) {
        return rolePermissionMapper.selectList(Wrappers.<RolePermission>lambdaQuery()
                        .eq(RolePermission::getRoleId, roleId))
                .stream()
                .map(RolePermission::getPermissionId)
                .toList();
    }

    public IPage<Role> page(String keyword, int pageNum, int pageSize) {
        return roleMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<Role>lambdaQuery()
                        .and(StringUtils.hasText(keyword), query -> query
                                .like(Role::getRoleCode, keyword)
                                .or()
                                .like(Role::getRoleName, keyword))
                        .orderByAsc(Role::getSort)
                        .orderByAsc(Role::getId));
    }

    public List<Role> listAll() {
        return roleMapper.selectList(Wrappers.<Role>lambdaQuery()
                .orderByAsc(Role::getSort)
                .orderByAsc(Role::getId));
    }

    public Role getByIdOrThrow(Long id) {
        Role role = id == null ? null : roleMapper.selectById(id);
        if (role == null) {
            throw BizException.paramError("角色不存在");
        }
        return role;
    }

    private boolean exists(Long count) {
        return count != null && count > 0;
    }
}