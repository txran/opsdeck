package com.tang.wcg.opsdeck.application.app;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.common.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 服务下还有版本时不能删除服务，否则记录和 jar 都会失去页面入口，变成隐形孤儿。
 */
class AppServiceDeleteVersionCheckTest {

    @Test
    void rejectsDeleteWhenVersionsStillExist() {
        AppMapper appMapper = mock(AppMapper.class);
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);

        App app = new App();
        app.setId(1L);
        app.setServiceCode("demo");
        when(appMapper.selectById(1L)).thenReturn(app);
        when(instanceMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(versionMapper.selectCount(any(Wrapper.class))).thenReturn(2L);

        AppService service = new AppService(appMapper, versionMapper, instanceMapper,
                mock(DataScopeService.class));

        assertThrows(BizException.class, () -> service.delete(1L));
        verify(appMapper, never()).deleteById(1L);
    }
}