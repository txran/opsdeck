package com.tang.wcg.omp.system.user;

import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.system.EnabledStatus;
import com.tang.wcg.omp.system.auth.Pbkdf2Sm3PasswordEncoder;
import com.tang.wcg.omp.system.role.Role;
import com.tang.wcg.omp.system.role.RoleMapper;
import com.tang.wcg.omp.system.scope.ScopePair;
import com.tang.wcg.omp.system.scope.UserScopeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserMapper userMapper;
    @Mock
    private UserRoleMapper userRoleMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private UserScopeService userScopeService;

    private UserService service;

    @BeforeEach
    void setUp() {
        PasswordEncoder encoder = new Pbkdf2Sm3PasswordEncoder();
        service = new UserService(userMapper, userRoleMapper, roleMapper, userScopeService, encoder);
    }

    @Test
    void create_user_hashes_password_and_requires_change() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(100L);
            return 1;
        });
        when(roleMapper.selectBatchIds(any())).thenReturn(List.of(role(1L)));

        service.create(new UserCreateRequest("zhangsan", "张三", "Admin@123",
                List.of(1L), List.of(new ScopePair(1L, 1L))));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(captor.capture());
        assertTrue(captor.getValue().getPasswordHash().startsWith("{pbkdf2-sm3}$100000$"));
        assertEquals(Boolean.TRUE, captor.getValue().getMustChangePassword());
        verify(userRoleMapper).insert(any(UserRole.class));
        verify(userScopeService).replaceScopes(eq(100L), anyList());
    }

    @Test
    void duplicate_username_is_rejected() {
        when(userMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service.create(new UserCreateRequest(
                "zhangsan", "张三", "Admin@123", List.of(), List.of())));
    }

    @Test
    void cannot_disable_last_enabled_super_admin() {
        when(userMapper.selectById(1L)).thenReturn(user(1L));
        when(userMapper.countUserRole(1L, "SUPER_ADMIN")).thenReturn(1L);
        when(userMapper.countEnabledSuperAdmins()).thenReturn(1L);

        assertThrows(BizException.class, () -> service.setStatus(1L, false, null));
    }

    @Test
    void cannot_delete_self() {
        when(userMapper.selectById(1L)).thenReturn(user(1L));

        assertThrows(BizException.class, () -> service.delete(1L, 1L));
    }

    private User user(Long id) {
        User user = new User();
        user.setId(id);
        user.setStatus(EnabledStatus.ENABLED);
        return user;
    }

    private Role role(Long id) {
        Role role = new Role();
        role.setId(id);
        return role;
    }
}