package com.tang.wcg.opsdeck.system.env;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.dept.Department;
import com.tang.wcg.opsdeck.system.dept.DepartmentService;
import com.tang.wcg.opsdeck.system.scope.UserScopeMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnvironmentServiceTest {

    @Mock
    private EnvironmentMapper envMapper;
    @Mock
    private DepartmentService departmentService;

    private EnvironmentService service;

    @BeforeEach
    void setUp() {
        service = new EnvironmentService(envMapper, departmentService, mock(UserScopeMapper.class), List.of());
    }

    @Test
    void last_environment_cannot_be_deleted() {
        when(envMapper.selectById(20L)).thenReturn(env(20L, 1L, EnabledStatus.ENABLED));
        when(envMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service.delete(20L));
    }

    @Test
    void last_enabled_environment_cannot_be_disabled() {
        when(envMapper.selectById(20L)).thenReturn(env(20L, 1L, EnabledStatus.ENABLED));
        when(envMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service.setStatus(20L, false));
    }

    @Test
    void create_environment_in_department() {
        when(departmentService.getByIdOrThrow(1L)).thenReturn(new Department());
        when(envMapper.selectCount(any())).thenReturn(0L);

        service.create(new EnvCreateRequest(1L, "uat", "UAT", 1));

        verify(envMapper).insert(any(Environment.class));
    }

    @Test
    void scope_pair_accepts_subtree_environment() {
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, EnabledStatus.ENABLED));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L, 2L));
        when(envMapper.selectById(5L)).thenReturn(env(5L, 2L, EnabledStatus.ENABLED));

        assertDoesNotThrow(() -> service.validateScopePair(1L, 5L));
    }

    @Test
    void scope_pair_rejects_environment_outside_subtree() {
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, EnabledStatus.ENABLED));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L));
        when(envMapper.selectById(5L)).thenReturn(env(5L, 2L, EnabledStatus.ENABLED));

        assertThrows(BizException.class, () -> service.validateScopePair(1L, 5L));
    }

    @Test
    void scope_pair_rejects_disabled_environment() {
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, EnabledStatus.ENABLED));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L));
        when(envMapper.selectById(5L)).thenReturn(env(5L, 1L, EnabledStatus.DISABLED));

        assertThrows(BizException.class, () -> service.validateScopePair(1L, 5L));
    }

    @Test
    void scope_pair_rejects_disabled_department() {
        when(departmentService.getByIdOrThrow(1L)).thenReturn(dept(1L, EnabledStatus.DISABLED));
        when(departmentService.subtreeIds(1L)).thenReturn(Set.of(1L));
        when(envMapper.selectById(5L)).thenReturn(env(5L, 1L, EnabledStatus.ENABLED));

        assertThrows(BizException.class, () -> service.validateScopePair(1L, 5L));
    }

    private Department dept(Long id, EnabledStatus status) {
        Department dept = new Department();
        dept.setId(id);
        dept.setStatus(status);
        return dept;
    }

    private Environment env(Long id, Long departmentId, EnabledStatus status) {
        Environment env = new Environment();
        env.setId(id);
        env.setDepartmentId(departmentId);
        env.setStatus(status);
        return env;
    }
}