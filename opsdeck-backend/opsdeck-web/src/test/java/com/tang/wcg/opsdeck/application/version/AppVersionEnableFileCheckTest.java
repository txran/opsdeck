package com.tang.wcg.opsdeck.application.version;

import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import com.tang.wcg.opsdeck.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * cleanFile 之后记录还在，用户仍能点「启用」；如果文件已经没了，启用必须当场拒绝，
 * 不能等到下一次部署预检才报错。
 */
class AppVersionEnableFileCheckTest {

    @Test
    void rejectsEnableWhenFileWasCleaned() {
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        VersionStorage storage = mock(VersionStorage.class);
        AppVersionService service = new AppVersionService(mock(AppMapper.class), versionMapper,
                mock(AppInstanceMapper.class), storage, mock(TransactionTemplate.class),
                mock(DataScopeService.class));

        AppVersion version = new AppVersion();
        version.setId(1L);
        version.setEnabled(false);
        when(versionMapper.selectById(1L)).thenReturn(version);
        when(storage.exists(version)).thenReturn(false);

        assertThrows(BizException.class, () -> service.setEnabled(1L, true));
        verify(versionMapper, never()).updateById(any(AppVersion.class));
    }

    @Test
    void enablesWhenFileStillExists() {
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        VersionStorage storage = mock(VersionStorage.class);
        AppVersionService service = new AppVersionService(mock(AppMapper.class), versionMapper,
                mock(AppInstanceMapper.class), storage, mock(TransactionTemplate.class),
                mock(DataScopeService.class));

        AppVersion version = new AppVersion();
        version.setId(1L);
        version.setEnabled(false);
        when(versionMapper.selectById(1L)).thenReturn(version);
        when(storage.exists(version)).thenReturn(true);

        service.setEnabled(1L, true);

        verify(versionMapper).updateById(any(AppVersion.class));
    }
}