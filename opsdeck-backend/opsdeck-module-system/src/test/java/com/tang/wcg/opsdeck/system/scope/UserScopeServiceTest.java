package com.tang.wcg.opsdeck.system.scope;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.env.EnvironmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserScopeServiceTest {

    @Mock
    private UserScopeMapper scopeMapper;
    @Mock
    private EnvironmentService environmentService;

    private UserScopeService service;

    @BeforeEach
    void setUp() {
        service = new UserScopeService(scopeMapper, environmentService);
    }

    @Test
    void scope_environment_must_belong_to_department_subtree() {
        doThrow(new BizException(40005, "invalid"))
                .when(environmentService).validateScopePair(2L, 9L);

        assertThrows(BizException.class, () -> service.replaceScopes(1L,
                List.of(new ScopePair(2L, 9L))));
    }

    @Test
    void replace_scopes_dedupes_pairs() {
        service.replaceScopes(1L, List.of(
                new ScopePair(1L, 1L),
                new ScopePair(1L, 1L),
                new ScopePair(2L, 2L)));

        verify(environmentService, times(2)).validateScopePair(any(), any());
        verify(scopeMapper, times(2)).insert(any(UserScope.class));
    }

    @Test
    void scopes_of_user_maps_pairs() {
        UserScope scope = new UserScope();
        scope.setDepartmentId(1L);
        scope.setEnvironmentId(2L);
        when(scopeMapper.selectList(any())).thenReturn(List.of(scope));

        assertEquals(List.of(new ScopePair(1L, 2L)), service.scopesOf(1L));
    }
}