package com.tang.wcg.opsdeck.system.role;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.permission.PermissionMapper;
import com.tang.wcg.opsdeck.system.user.UserRoleMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleServiceTest {

    @Mock
    private RoleMapper roleMapper;
    @Mock
    private UserRoleMapper userRoleMapper;
    @Mock
    private RolePermissionMapper rolePermissionMapper;
    @Mock
    private PermissionMapper permissionMapper;

    private RoleService service;

    @BeforeEach
    void setUp() {
        service = new RoleService(roleMapper, userRoleMapper, rolePermissionMapper, permissionMapper);
    }

    @Test
    void built_in_role_cannot_be_deleted() {
        when(roleMapper.selectById(1L)).thenReturn(role(1L, true));

        assertThrows(BizException.class, () -> service.delete(1L));
    }

    @Test
    void role_with_users_cannot_be_deleted() {
        when(roleMapper.selectById(5L)).thenReturn(role(5L, false));
        when(userRoleMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service.delete(5L));
    }

    @Test
    void duplicate_role_code_is_rejected() {
        when(roleMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service.create(
                new RoleCreateRequest("OPS", "运维", null, 0)));
    }

    @Test
    void update_permissions_rejects_missing_permission() {
        when(roleMapper.selectById(5L)).thenReturn(role(5L, false));
        when(permissionMapper.selectBatchIds(any())).thenReturn(List.of());

        assertThrows(BizException.class, () -> service.updatePermissions(
                new RolePermissionUpdateRequest(5L, List.of(99L))));
    }

    private Role role(Long id, boolean builtIn) {
        Role role = new Role();
        role.setId(id);
        role.setBuiltIn(builtIn);
        return role;
    }
}