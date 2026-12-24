package com.tang.wcg.opsdeck.system.auth;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.RedisUtil;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import com.tang.wcg.opsdeck.system.dept.Department;
import com.tang.wcg.opsdeck.system.dept.DepartmentService;
import com.tang.wcg.opsdeck.system.env.Environment;
import com.tang.wcg.opsdeck.system.env.EnvironmentService;
import com.tang.wcg.opsdeck.system.permission.PermissionCatalog;
import com.tang.wcg.opsdeck.system.permission.PermissionService;
import com.tang.wcg.opsdeck.system.scope.ScopePair;
import com.tang.wcg.opsdeck.system.scope.UserScopeService;
import com.tang.wcg.opsdeck.system.user.User;
import com.tang.wcg.opsdeck.system.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserService userService;
    @Mock
    private UserScopeService userScopeService;
    @Mock
    private EnvironmentService environmentService;
    @Mock
    private DepartmentService departmentService;
    @Mock
    private PermissionService permissionService;
    @Mock
    private LoginAttemptService loginAttemptService;
    @Mock
    private RedisUtil redis;

    private AuthService authService;
    private PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        encoder = new Pbkdf2Sm3PasswordEncoder();
        authService = new AuthService(userService, userScopeService, environmentService,
                departmentService, permissionService, encoder,
                loginAttemptService, redis);
        lenient().when(redis.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
    }

    @Test
    void login_with_one_scope_still_requires_scope_selection() {
        when(loginAttemptService.isLocked("admin", "127.0.0.1")).thenReturn(false);
        when(userService.findByUsername("admin")).thenReturn(user());
        when(userService.hasSuperAdminRole(1L)).thenReturn(false);
        when(userScopeService.scopesOf(1L)).thenReturn(List.of(new ScopePair(1L, 1L)));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L));
        when(departmentService.listAll()).thenReturn(List.of(dept(1L, "总部")));
        when(environmentService.listAll()).thenReturn(List.of(env(1L, 1L, "dev")));
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, "总部"));
        when(environmentService.getByIdOrThrow(1L)).thenReturn(env(1L, 1L, "dev"));

        LoginResult result = authService.login(request("admin", "Admin@123"), "127.0.0.1");

        assertTrue(result.needScope());
        assertNull(result.principal());
        assertEquals(1L, result.userId());
        assertEquals(1, result.scopes().size());
        assertEquals(1L, result.scopes().get(0).departmentId());
        assertEquals(1L, result.scopes().get(0).environmentId());
    }

    @Test
    void login_with_multiple_scopes_requires_scope_selection() {
        when(loginAttemptService.isLocked("admin", "127.0.0.1")).thenReturn(false);
        when(userService.findByUsername("admin")).thenReturn(user());
        when(userService.hasSuperAdminRole(1L)).thenReturn(false);
        when(userScopeService.scopesOf(1L)).thenReturn(List.of(
                new ScopePair(1L, 1L), new ScopePair(1L, 2L)));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L));
        when(departmentService.listAll()).thenReturn(List.of(dept(1L, "总部")));
        when(environmentService.listAll()).thenReturn(List.of(
                env(1L, 1L, "dev"), env(2L, 1L, "prod")));
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, "总部"));
        when(environmentService.getByIdOrThrow(1L)).thenReturn(env(1L, 1L, "dev"));
        when(environmentService.getByIdOrThrow(2L)).thenReturn(env(2L, 1L, "prod"));

        LoginResult result = authService.login(request("admin", "Admin@123"), "127.0.0.1");

        assertTrue(result.needScope());
        assertEquals(1L, result.userId());
        assertNotNull(result.scopes());
    }

    @Test
    void locked_account_is_rejected() {
        when(loginAttemptService.isLocked("admin", "127.0.0.1")).thenReturn(true);

        BizException error = assertThrows(BizException.class,
                () -> authService.login(request("admin", "Admin@123"), "127.0.0.1"));
        assertEquals(SystemErrorCode.AUTH_LOCKED.getCode(), error.getCode());
    }

    @Test
    void select_scope_rejects_unauthorized_pair() {
        when(userService.getByIdOrThrow(1L)).thenReturn(user());
        when(userService.hasSuperAdminRole(1L)).thenReturn(false);
        when(userScopeService.scopesOf(1L)).thenReturn(List.of(new ScopePair(1L, 1L)));
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, "总部"));
        when(environmentService.getByIdOrThrow(1L)).thenReturn(env(1L, 1L, "dev"));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L));

        assertThrows(BizException.class, () -> authService.selectScope(1L, 2L, 2L));
    }

    @Test
    void super_admin_scope_options_expand_bound_department_subtree() {
        when(loginAttemptService.isLocked("admin", "127.0.0.1")).thenReturn(false);
        when(userService.findByUsername("admin")).thenReturn(user());
        when(userService.hasSuperAdminRole(1L)).thenReturn(true);
        when(userScopeService.scopesOf(1L)).thenReturn(List.of(new ScopePair(1L, 1L)));
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, "总部"));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L, 2L));
        Department branch = dept(2L, "分部A");
        branch.setStatus(EnabledStatus.ENABLED);
        when(departmentService.listAll()).thenReturn(List.of(dept(1L, "总部"), branch));
        when(environmentService.listAll()).thenReturn(List.of(
                env(1L, 1L, "dev"), env(2L, 2L, "dev")));

        LoginResult result = authService.login(request("admin", "Admin@123"), "127.0.0.1");

        assertTrue(result.needScope());
        assertEquals(2, result.scopes().size());
        assertTrue(result.scopes().stream().anyMatch(o -> o.departmentId().equals(1L)
                && o.environmentId().equals(1L)));
        assertTrue(result.scopes().stream().anyMatch(o -> o.departmentId().equals(2L)
                && "分部A".equals(o.departmentName())
                && o.environmentId().equals(2L)
                && "分部A".equals(o.environmentDepartmentName())));
    }

    @Test
    void super_admin_can_select_expanded_child_department_scope() {
        when(userService.getByIdOrThrow(1L)).thenReturn(user());
        when(userService.hasSuperAdminRole(1L)).thenReturn(true);
        when(userScopeService.scopesOf(1L)).thenReturn(List.of(new ScopePair(1L, 1L)));
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, "总部"));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L, 2L));
        when(departmentService.subtreeIds(2L)).thenReturn(Set.of(2L));
        when(environmentService.listAll()).thenReturn(List.of(
                env(1L, 1L, "dev"), env(2L, 2L, "dev")));

        UserPrincipal principal = authService.selectScope(1L, 2L, 2L);

        assertEquals(2L, principal.getDepartmentId());
        assertEquals(2L, principal.getEnvironmentId());
        assertEquals(Set.of(2L), principal.getDepartmentIds());
    }

    @Test
    void branch_super_admin_cannot_select_other_branch_env() {
        when(userService.getByIdOrThrow(1L)).thenReturn(user());
        when(userService.hasSuperAdminRole(1L)).thenReturn(true);
        when(userScopeService.scopesOf(1L)).thenReturn(List.of(new ScopePair(2L, 2L)));
        when(departmentService.getByIdOrThrow(2L)).thenReturn(dept(2L, "分部A"));
        when(departmentService.subtreeIds(2L)).thenReturn(Set.of(2L));
        when(environmentService.listAll()).thenReturn(List.of(
                env(1L, 1L, "dev"), env(2L, 2L, "dev")));

        assertThrows(BizException.class, () -> authService.selectScope(1L, 3L, 1L));
    }

    @Test
    void catalog_contains_system_menu_and_server_create() {
        Set<String> codes = PermissionCatalog.allCodes();
        assertTrue(codes.contains("menu:system"));
        assertTrue(codes.contains("server:create"));
        assertTrue(codes.contains("system:audit:query") || codes.contains("menu:system:audit"));
    }

    private LoginRequest request(String username, String password) {
        return new LoginRequest(username, password, System.currentTimeMillis(),
                "nonce-" + System.nanoTime());
    }

    private User user() {
        User user = new User();
        user.setId(1L);
        user.setUsername("admin");
        user.setDisplayName("管理员");
        user.setPasswordHash(encoder.encode("Admin@123"));
        user.setStatus(EnabledStatus.ENABLED);
        user.setMustChangePassword(false);
        return user;
    }

    private Department dept(Long id, String name) {
        Department dept = new Department();
        dept.setId(id);
        dept.setDeptName(name);
        dept.setStatus(EnabledStatus.ENABLED);
        return dept;
    }

    private Environment env(Long id, Long departmentId, String name) {
        Environment env = new Environment();
        env.setId(id);
        env.setDepartmentId(departmentId);
        env.setEnvName(name);
        env.setStatus(EnabledStatus.ENABLED);
        return env;
    }
}