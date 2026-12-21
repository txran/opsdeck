package com.tang.wcg.opsdeck.system.user;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.auth.Pbkdf2Sm3PasswordEncoder;
import com.tang.wcg.opsdeck.system.auth.Sm2TestCipher;
import com.tang.wcg.opsdeck.system.role.Role;
import com.tang.wcg.opsdeck.system.role.RoleMapper;
import com.tang.wcg.opsdeck.system.scope.ScopePair;
import com.tang.wcg.opsdeck.system.scope.UserScopeService;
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

        service.create(new UserCreateRequest("zhangsan", "张三", Sm2TestCipher.encrypt("Admin@1234"),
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
                "zhangsan", "张三", Sm2TestCipher.encrypt("Admin@1234"), List.of(), List.of())));
    }

    @Test
    void create_rejects_plaintext_password() {
        when(userMapper.selectCount(any())).thenReturn(0L);

        assertThrows(BizException.class, () -> service.create(new UserCreateRequest(
                "zhangsan", "张三", "Admin@123", List.of(), List.of())));
    }

    @Test
    void create_rejects_weak_password() {
        when(userMapper.selectCount(any())).thenReturn(0L);

        assertThrows(BizException.class, () -> service.create(new UserCreateRequest(
                "zhangsan", "张三", Sm2TestCipher.encrypt("1234567890"), List.of(), List.of())));
    }

    @Test
    void duplicate_key_on_insert_maps_to_username_exists() {
        when(userMapper.selectCount(any())).thenReturn(0L);
        when(userMapper.insert(any(User.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("dup"));

        BizException error = assertThrows(BizException.class, () -> service.create(new UserCreateRequest(
                "zhangsan", "张三", Sm2TestCipher.encrypt("Admin@1234"), List.of(), List.of())));
        assertEquals(com.tang.wcg.opsdeck.system.SystemErrorCode.USERNAME_EXISTS.getCode(), error.getCode());
    }

    @Test
    void reset_password_accepts_sm2_cipher() {
        when(userMapper.selectById(1L)).thenReturn(user(1L));

        service.resetPassword(1L, Sm2TestCipher.encrypt("Reset@1234"));
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userMapper).updateById(captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().getMustChangePassword());
        assertTrue(captor.getValue().getPasswordHash().startsWith("{pbkdf2-sm3}$100000$"));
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