package com.tang.wcg.opsdeck.system.dept;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.env.Environment;
import com.tang.wcg.opsdeck.system.env.EnvironmentMapper;
import com.tang.wcg.opsdeck.system.scope.UserScopeMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepartmentServiceTest {

    @Mock
    private DepartmentMapper deptMapper;
    @Mock
    private EnvironmentMapper envMapper;

    private DepartmentService service;

    @BeforeEach
    void setUp() {
        service = new DepartmentService(deptMapper, envMapper, mock(UserScopeMapper.class), List.of());
    }

    @Test
    void create_department_creates_dev_environment() {
        when(deptMapper.selectCount(any())).thenReturn(0L);
        when(deptMapper.insert(any(Department.class))).thenAnswer(invocation -> {
            Department dept = invocation.getArgument(0);
            dept.setId(10L);
            return 1;
        });

        Long id = service.create(new DeptCreateRequest("研发部", "RND", null, 0));

        assertEquals(10L, id);
        ArgumentCaptor<Environment> captor = ArgumentCaptor.forClass(Environment.class);
        verify(envMapper).insert(captor.capture());
        assertEquals(10L, captor.getValue().getDepartmentId());
        assertEquals("dev", captor.getValue().getEnvCode());
    }

    @Test
    void delete_department_with_environment_is_rejected() {
        when(deptMapper.selectById(10L)).thenReturn(dept(10L, 1L));
        when(deptMapper.selectCount(any())).thenReturn(0L);
        when(envMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BizException.class, () -> service.delete(10L));
    }

    @Test
    void top_level_department_cannot_be_deleted() {
        when(deptMapper.selectById(1L)).thenReturn(dept(1L, null));

        assertThrows(BizException.class, () -> service.delete(1L));
    }

    @Test
    void subtree_ids_contains_all_descendants() {
        when(deptMapper.selectList(any())).thenReturn(List.of(
                dept(1L, null), dept(2L, 1L), dept(3L, 2L), dept(4L, 1L)));

        assertEquals(Set.of(1L, 2L, 3L, 4L), service.subtreeIds(1L));
        assertEquals(Set.of(2L, 3L), service.subtreeIds(2L));
    }

    private Department dept(Long id, Long parentId) {
        Department dept = new Department();
        dept.setId(id);
        dept.setParentId(parentId);
        return dept;
    }
}