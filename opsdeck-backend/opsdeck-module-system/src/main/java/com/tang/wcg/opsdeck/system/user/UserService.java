package com.tang.wcg.opsdeck.system.user;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import com.tang.wcg.opsdeck.system.auth.PasswordPolicy;
import com.tang.wcg.opsdeck.system.role.Role;
import com.tang.wcg.opsdeck.system.role.RoleMapper;
import com.tang.wcg.opsdeck.system.scope.UserScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 用户管理。密码只存 PBKDF2-HMAC-SM3 摘要；用户可绑定多个角色与多个授权范围。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final RoleMapper roleMapper;
    private final UserScopeService userScopeService;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public Long create(UserCreateRequest request) {
        String username = request.username().trim();
        if (exists(userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .eq(User::getUsername, username)))) {
            throw new BizException(SystemErrorCode.USERNAME_EXISTS);
        }
        User user = new User();
        user.setUsername(username);
        user.setDisplayName(request.displayName().trim());
        user.setPasswordHash(passwordEncoder.encode(PasswordPolicy.decodeCipher(request.passwordCipher())));
        user.setStatus(EnabledStatus.ENABLED);
        user.setMustChangePassword(true);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // 并发创建同名用户，或用户名与已逻辑删除用户冲突（用户名不复用）
            throw new BizException(SystemErrorCode.USERNAME_EXISTS);
        }

        replaceRoles(user.getId(), request.roleIds());
        userScopeService.replaceScopes(user.getId(), request.scopes());
        return user.getId();
    }

    @Transactional
    public void update(UserUpdateRequest request) {
        User user = getByIdOrThrow(request.id());
        user.setDisplayName(request.displayName().trim());
        userMapper.updateById(user);
        if (request.roleIds() != null) {
            if (user.getStatus() == EnabledStatus.ENABLED
                    && hasSuperAdminRole(user.getId())
                    && !containsSuperAdminRole(request.roleIds())
                    && enabledSuperAdmins() <= 1) {
                throw new BizException(SystemErrorCode.LAST_SUPER_ADMIN);
            }
            replaceRoles(user.getId(), request.roleIds());
        }
        if (request.scopes() != null) {
            userScopeService.replaceScopes(user.getId(), request.scopes());
        }
    }

    @Transactional
    public void delete(Long id, Long operatorId) {
        User user = getByIdOrThrow(id);
        if (Objects.equals(id, operatorId)) {
            throw BizException.paramError("不能删除自己");
        }
        if (hasSuperAdminRole(id) && enabledSuperAdmins() <= 1) {
            throw new BizException(SystemErrorCode.LAST_SUPER_ADMIN);
        }
        userMapper.deleteById(id);
        userRoleMapper.delete(Wrappers.<UserRole>lambdaQuery().eq(UserRole::getUserId, id));
        userScopeService.removeScopes(id);
    }

    public void setStatus(Long id, boolean enabled, Long operatorId) {
        User user = getByIdOrThrow(id);
        if (!enabled) {
            if (Objects.equals(id, operatorId)) {
                throw BizException.paramError("不能禁用自己");
            }
            if (hasSuperAdminRole(id) && enabledSuperAdmins() <= 1) {
                throw new BizException(SystemErrorCode.LAST_SUPER_ADMIN);
            }
        }
        user.setStatus(enabled ? EnabledStatus.ENABLED : EnabledStatus.DISABLED);
        userMapper.updateById(user);
    }

    public void resetPassword(Long id, String newPasswordCipher) {
        User user = getByIdOrThrow(id);
        user.setPasswordHash(passwordEncoder.encode(PasswordPolicy.decodeCipher(newPasswordCipher)));
        user.setMustChangePassword(true);
        userMapper.updateById(user);
    }

    public void changePassword(Long userId, String oldPassword, String newPassword) {
        User user = getByIdOrThrow(userId);
        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw BizException.paramError("旧密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        userMapper.updateById(user);
    }

    public User findByUsername(String username) {
        return userMapper.selectOne(Wrappers.<User>lambdaQuery()
                .eq(User::getUsername, username)
                .last("LIMIT 1"));
    }

    public void markLoginSuccess(Long userId) {
        User user = getByIdOrThrow(userId);
        user.setLastLoginTime(LocalDateTime.now());
        userMapper.updateById(user);
    }

    public List<String> usernamesOfRole(Long roleId) {
        return userMapper.selectUsernamesByRoleId(roleId);
    }

    public List<String> usernamesOfDepartments(Collection<Long> departmentIds) {
        if (departmentIds == null || departmentIds.isEmpty()) {
            return List.of();
        }
        return userMapper.selectUsernamesByDepartments(departmentIds);
    }

    public List<String> usernamesOfEnvironment(Long environmentId) {
        return userMapper.selectUsernamesByEnvironment(environmentId);
    }

    public List<Long> rolesOf(Long userId) {
        return userRoleMapper.selectList(Wrappers.<UserRole>lambdaQuery()
                        .eq(UserRole::getUserId, userId))
                .stream()
                .map(UserRole::getRoleId)
                .toList();
    }

    public IPage<User> page(String keyword, int pageNum, int pageSize) {
        return userMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<User>lambdaQuery()
                        .and(StringUtils.hasText(keyword), query -> query
                                .like(User::getUsername, keyword)
                                .or()
                                .like(User::getDisplayName, keyword))
                        .orderByAsc(User::getId));
    }

    public User getByIdOrThrow(Long id) {
        User user = id == null ? null : userMapper.selectById(id);
        if (user == null) {
            throw BizException.paramError("用户不存在");
        }
        return user;
    }

    public UserDetailVO detail(Long id) {
        User user = getByIdOrThrow(id);
        UserDetailVO vo = new UserDetailVO();
        copy(user, vo);
        vo.setRoleIds(rolesOf(id));
        vo.setScopes(userScopeService.scopesOf(id));
        return vo;
    }

    public UserVO toVO(User user) {
        UserVO vo = new UserVO();
        copy(user, vo);
        return vo;
    }

    private void copy(User user, UserVO vo) {
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setDisplayName(user.getDisplayName());
        vo.setStatus(user.getStatus());
        vo.setMustChangePassword(user.getMustChangePassword());
        vo.setLastLoginTime(user.getLastLoginTime());
    }

    public boolean hasSuperAdminRole(Long userId) {
        Long count = userMapper.countUserRole(userId, "SUPER_ADMIN");
        return count != null && count > 0;
    }

    private boolean containsSuperAdminRole(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return false;
        }
        List<Role> roles = roleMapper.selectBatchIds(new LinkedHashSet<>(roleIds));
        return roles.stream().anyMatch(role -> "SUPER_ADMIN".equals(role.getRoleCode()));
    }

    private void replaceRoles(Long userId, List<Long> roleIds) {
        if (roleIds == null) {
            return;
        }
        Set<Long> unique = new LinkedHashSet<>(roleIds);
        if (!unique.isEmpty()) {
            List<Role> roles = roleMapper.selectBatchIds(unique);
            if (roles.size() != unique.size()) {
                throw BizException.paramError("角色不存在");
            }
        }
        userRoleMapper.delete(Wrappers.<UserRole>lambdaQuery().eq(UserRole::getUserId, userId));
        for (Long roleId : unique) {
            UserRole relation = new UserRole();
            relation.setUserId(userId);
            relation.setRoleId(roleId);
            userRoleMapper.insert(relation);
        }
    }

    private long enabledSuperAdmins() {
        Long count = userMapper.countEnabledSuperAdmins();
        return count == null ? 0 : count;
    }

    private boolean exists(Long count) {
        return count != null && count > 0;
    }
}