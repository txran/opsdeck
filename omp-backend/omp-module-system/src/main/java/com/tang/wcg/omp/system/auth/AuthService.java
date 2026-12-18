package com.tang.wcg.omp.system.auth;

import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.util.Sm2Util;
import com.tang.wcg.omp.system.EnabledStatus;
import com.tang.wcg.omp.system.SystemErrorCode;
import com.tang.wcg.omp.system.dept.Department;
import com.tang.wcg.omp.system.dept.DepartmentService;
import com.tang.wcg.omp.system.env.Environment;
import com.tang.wcg.omp.system.env.EnvironmentService;
import com.tang.wcg.omp.system.permission.PermissionCatalog;
import com.tang.wcg.omp.system.permission.PermissionService;
import com.tang.wcg.omp.system.scope.ScopePair;
import com.tang.wcg.omp.system.scope.UserScopeService;
import com.tang.wcg.omp.system.user.User;
import com.tang.wcg.omp.system.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 认证：两步登录、范围选择/切换、改密。
 * <p>
 * 角色不绑定部门；数据可见范围由用户绑定的部门及部门树决定：
 * 普通用户只能使用显式绑定的（部门, 环境）范围；
 * 超级管理员绑定部门后可选择该部门子树内所有启用环境，因此顶层部门超管可看全部，
 * 分部超管只能看本分部及子部门。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final long CLOCK_SKEW_MILLIS = 5 * 60 * 1000L;
    private static final String NONCE_PREFIX = "omp:auth:nonce:";

    private final UserService userService;
    private final UserScopeService userScopeService;
    private final EnvironmentService environmentService;
    private final DepartmentService departmentService;
    private final PermissionService permissionService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptService loginAttemptService;
    private final StringRedisTemplate redis;

    public LoginResult login(LoginRequest request, String clientIp) {
        String username = request.username().trim();
        if (request.timestamp() == null
                || Math.abs(System.currentTimeMillis() - request.timestamp()) > CLOCK_SKEW_MILLIS) {
            throw BizException.paramError("请求已过期，请刷新页面重试");
        }
        Boolean fresh = redis.opsForValue().setIfAbsent(NONCE_PREFIX + request.nonce(), "1",
                Duration.ofMinutes(5));
        if (!Boolean.TRUE.equals(fresh)) {
            throw BizException.paramError("请求已处理，请勿重复提交");
        }
        if (loginAttemptService.isLocked(username, clientIp)) {
            throw new BizException(SystemErrorCode.AUTH_LOCKED);
        }

        User user = userService.findByUsername(username);
        String rawPassword = Sm2Util.unwrap(request.passwordCipher());
        if (user == null || rawPassword == null
                || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            loginAttemptService.onFailure(username, clientIp);
            throw new BizException(SystemErrorCode.AUTH_BAD_CREDENTIALS);
        }
        if (user.getStatus() != EnabledStatus.ENABLED) {
            throw new BizException(SystemErrorCode.AUTH_DISABLED);
        }

        loginAttemptService.onSuccess(username, clientIp);
        userService.markLoginSuccess(user.getId());

        boolean superAdmin = userService.hasSuperAdminRole(user.getId());
        List<ScopePair> pairs = scopesFor(user.getId(), superAdmin);
        if (pairs.isEmpty()) {
            throw new BizException(SystemErrorCode.AUTH_NO_SCOPE);
        }
        List<ScopeOption> options = toOptions(pairs);
        if (pairs.size() == 1) {
            UserPrincipal principal = buildPrincipal(user, pairs.get(0), superAdmin);
            return new LoginResult(false, options, superAdmin, principal, user.getId(), me(principal));
        }
        return new LoginResult(true, options, superAdmin, null, user.getId(), null);
    }

    public UserPrincipal selectScope(Long userId, Long departmentId, Long environmentId) {
        return resolveScope(userId, departmentId, environmentId);
    }

    public UserPrincipal switchScope(Long userId, Long departmentId, Long environmentId) {
        return resolveScope(userId, departmentId, environmentId);
    }

    public List<ScopeOption> scopes(UserPrincipal principal) {
        return toOptions(scopesFor(principal.getUserId(), principal.isSuperAdmin()));
    }

    public MeVO me(UserPrincipal principal) {
        List<ScopePair> pairs = scopesFor(principal.getUserId(), principal.isSuperAdmin());
        List<ScopeOption> options = toOptions(pairs);
        return new MeVO(
                principal.getUserId(),
                principal.getUsername(),
                principal.getDisplayName(),
                option(principal.getDepartmentId(), principal.getEnvironmentId()),
                options,
                principal.getPermissions(),
                permissionService.menuTree(principal.isSuperAdmin(), principal.getPermissions()),
                principal.isMustChangePassword()
        );
    }

    public void changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        String oldPassword = Sm2Util.unwrap(request.oldPasswordCipher());
        String newPassword = PasswordPolicy.decodeCipher(request.newPasswordCipher());
        userService.changePassword(principal.getUserId(), oldPassword, newPassword);
    }

    private UserPrincipal resolveScope(Long userId, Long departmentId, Long environmentId) {
        User user = userService.getByIdOrThrow(userId);
        if (user.getStatus() != EnabledStatus.ENABLED) {
            throw new BizException(SystemErrorCode.AUTH_DISABLED);
        }
        boolean superAdmin = userService.hasSuperAdminRole(userId);
        ScopePair target = new ScopePair(departmentId, environmentId);
        boolean allowed = scopesFor(userId, superAdmin).stream().anyMatch(target::equals);
        if (!allowed) {
            throw new BizException(SystemErrorCode.AUTH_SCOPE_INVALID);
        }
        environmentService.validateScopePair(departmentId, environmentId);
        return buildPrincipal(user, target, superAdmin);
    }

    private UserPrincipal buildPrincipal(User user, ScopePair pair, boolean superAdmin) {
        Set<String> permissions = new LinkedHashSet<>();
        if (superAdmin) {
            permissions.addAll(PermissionCatalog.allCodes());
            permissions.add("ROLE_SUPER_ADMIN");
        } else {
            permissions.addAll(permissionService.codesOf(user.getId()));
        }
        return new UserPrincipal(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                pair.departmentId(),
                pair.environmentId(),
                departmentService.subtreeIds(pair.departmentId()),
                superAdmin,
                Boolean.TRUE.equals(user.getMustChangePassword()),
                permissions
        );
    }

    private List<ScopePair> scopesFor(Long userId, boolean superAdmin) {
        List<ScopePair> bound = userScopeService.scopesOf(userId);
        if (!superAdmin) {
            List<ScopePair> result = new ArrayList<>();
            for (ScopePair pair : bound) {
                if (isSelectable(pair)) {
                    result.add(pair);
                }
            }
            return result;
        }
        // 超管也受绑定部门约束：绑定部门的子树内所有启用环境都作为可选范围；
        // 顶层部门（如总部）的子树覆盖下级分部，因此总部超管可查看全部，分部超管只能看本子树。
        Set<ScopePair> expanded = new LinkedHashSet<>();
        List<Environment> environments = environmentService.listAll();
        for (ScopePair pair : bound) {
            Department dept;
            try {
                dept = departmentService.getByIdOrThrow(pair.departmentId());
            } catch (BizException e) {
                continue;
            }
            if (dept.getStatus() != EnabledStatus.ENABLED) {
                continue;
            }
            Set<Long> subtree = departmentService.subtreeIds(dept.getId());
            for (Environment env : environments) {
                if (env.getStatus() == EnabledStatus.ENABLED
                        && subtree.contains(env.getDepartmentId())) {
                    expanded.add(new ScopePair(dept.getId(), env.getId()));
                }
            }
        }
        return new ArrayList<>(expanded);
    }

    private boolean isSelectable(ScopePair pair) {
        Department dept;
        Environment env;
        try {
            dept = departmentService.getByIdOrThrow(pair.departmentId());
            env = environmentService.getByIdOrThrow(pair.environmentId());
        } catch (BizException e) {
            return false;
        }
        return dept.getStatus() == EnabledStatus.ENABLED
                && env.getStatus() == EnabledStatus.ENABLED
                && departmentService.subtreeIds(pair.departmentId()).contains(env.getDepartmentId());
    }

    private List<ScopeOption> toOptions(List<ScopePair> pairs) {
        Map<Long, Department> departments = new HashMap<>();
        for (Department dept : departmentService.listAll()) {
            departments.put(dept.getId(), dept);
        }
        Map<Long, Environment> environments = new HashMap<>();
        for (Environment env : environmentService.listAll()) {
            environments.put(env.getId(), env);
        }
        List<ScopeOption> options = new ArrayList<>();
        for (ScopePair pair : pairs) {
            Department dept = departments.get(pair.departmentId());
            Environment env = environments.get(pair.environmentId());
            if (dept != null && env != null) {
                Department envDept = departments.get(env.getDepartmentId());
                options.add(new ScopeOption(dept.getId(), dept.getDeptName(),
                        env.getId(), env.getEnvName(),
                        envDept == null ? dept.getDeptName() : envDept.getDeptName()));
            }
        }
        return options;
    }

    private ScopeOption option(Long departmentId, Long environmentId) {
        Department dept = departmentService.getByIdOrThrow(departmentId);
        Environment env = environmentService.getByIdOrThrow(environmentId);
        Department envDept = departmentService.getByIdOrThrow(env.getDepartmentId());
        return new ScopeOption(dept.getId(), dept.getDeptName(), env.getId(), env.getEnvName(),
                envDept.getDeptName());
    }
}
