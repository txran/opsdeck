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
 * 认证：两步登录、切换上下文、改密。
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
    private final PreAuthTokenService preAuthTokenService;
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
            return new LoginResult(false, null, options, principal, me(principal));
        }
        String token = preAuthTokenService.create(user.getId());
        return new LoginResult(true, token, options, null, null);
    }

    public UserPrincipal selectScope(String preAuthToken, Long departmentId, Long environmentId) {
        Long userId = preAuthTokenService.consume(preAuthToken);
        User user = userService.getByIdOrThrow(userId);
        if (user.getStatus() != EnabledStatus.ENABLED) {
            throw new BizException(SystemErrorCode.AUTH_DISABLED);
        }
        boolean superAdmin = userService.hasSuperAdminRole(userId);
        if (!superAdmin && !userScopeService.hasScope(userId, departmentId, environmentId)) {
            throw new BizException(SystemErrorCode.AUTH_SCOPE_INVALID);
        }
        environmentService.validateScopePair(departmentId, environmentId);
        return buildPrincipal(user, new ScopePair(departmentId, environmentId), superAdmin);
    }

    public UserPrincipal switchScope(UserPrincipal current, Long departmentId, Long environmentId) {
        User user = userService.getByIdOrThrow(current.getUserId());
        if (user.getStatus() != EnabledStatus.ENABLED) {
            throw new BizException(SystemErrorCode.AUTH_DISABLED);
        }
        boolean superAdmin = userService.hasSuperAdminRole(user.getId());
        if (!superAdmin && !userScopeService.hasScope(user.getId(), departmentId, environmentId)) {
            throw new BizException(SystemErrorCode.AUTH_SCOPE_INVALID);
        }
        environmentService.validateScopePair(departmentId, environmentId);
        return buildPrincipal(user, new ScopePair(departmentId, environmentId), superAdmin);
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
        String newPassword = Sm2Util.unwrap(request.newPasswordCipher());
        validatePassword(newPassword);
        userService.changePassword(principal.getUserId(), oldPassword, newPassword);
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
        List<ScopePair> pairs = superAdmin ? allScopes() : userScopeService.scopesOf(userId);
        List<ScopePair> result = new ArrayList<>();
        for (ScopePair pair : pairs) {
            if (isSelectable(pair)) {
                result.add(pair);
            }
        }
        return result;
    }

    private boolean isSelectable(ScopePair pair) {
        Department dept = departmentService.getByIdOrThrow(pair.departmentId());
        Environment env = environmentService.getByIdOrThrow(pair.environmentId());
        return dept.getStatus() == EnabledStatus.ENABLED
                && env.getStatus() == EnabledStatus.ENABLED
                && departmentService.subtreeIds(pair.departmentId()).contains(env.getDepartmentId());
    }

    private List<ScopePair> allScopes() {
        List<Department> departments = departmentService.listAll().stream()
                .filter(dept -> dept.getStatus() == EnabledStatus.ENABLED)
                .toList();
        List<Environment> environments = environmentService.listAll().stream()
                .filter(env -> env.getStatus() == EnabledStatus.ENABLED)
                .toList();
        List<ScopePair> pairs = new ArrayList<>();
        for (Department dept : departments) {
            Set<Long> subtree = departmentService.subtreeIds(dept.getId());
            for (Environment env : environments) {
                if (subtree.contains(env.getDepartmentId())) {
                    pairs.add(new ScopePair(dept.getId(), env.getId()));
                }
            }
        }
        return pairs;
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
                options.add(new ScopeOption(dept.getId(), dept.getDeptName(), env.getId(), env.getEnvName()));
            }
        }
        return options;
    }

    private ScopeOption option(Long departmentId, Long environmentId) {
        Department dept = departmentService.getByIdOrThrow(departmentId);
        Environment env = environmentService.getByIdOrThrow(environmentId);
        return new ScopeOption(dept.getId(), dept.getDeptName(), env.getId(), env.getEnvName());
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 10) {
            throw BizException.paramError("密码至少 10 位");
        }
        int classes = 0;
        if (password.matches(".*[a-z].*")) {
            classes++;
        }
        if (password.matches(".*[A-Z].*")) {
            classes++;
        }
        if (password.matches(".*[0-9].*")) {
            classes++;
        }
        if (password.matches(".*[^a-zA-Z0-9].*")) {
            classes++;
        }
        if (classes < 3) {
            throw BizException.paramError("密码需包含大小写字母、数字、特殊字符中的至少 3 类");
        }
    }
}