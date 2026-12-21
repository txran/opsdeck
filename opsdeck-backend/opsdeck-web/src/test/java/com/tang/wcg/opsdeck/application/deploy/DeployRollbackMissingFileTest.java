package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.JdkResolver;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.application.version.VersionStorage;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 回滚和部署一样要先确认制品还在；文件被清理后即使记录重新启用，也必须立即拒绝。
 */
class DeployRollbackMissingFileTest {

    @Test
    void rejectsRollbackWhenVersionFileWasCleaned() {
        DeployTaskMapper taskMapper = mock(DeployTaskMapper.class);
        DeployItemMapper itemMapper = mock(DeployItemMapper.class);
        AppMapper appMapper = mock(AppMapper.class);
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        ServerMapper serverMapper = mock(ServerMapper.class);
        VersionStorage versionStorage = mock(VersionStorage.class);

        AppInstance instance = new AppInstance();
        instance.setId(1L);
        instance.setServiceId(10L);
        instance.setServerId(20L);
        instance.setPort(8080);
        instance.setVersionId(99L);
        when(instanceMapper.selectById(1L)).thenReturn(instance);

        App app = new App();
        app.setId(10L);
        when(appMapper.selectById(10L)).thenReturn(app);

        AppVersion version = new AppVersion();
        version.setId(30L);
        version.setServiceId(10L);
        version.setEnabled(true);
        when(versionMapper.selectById(30L)).thenReturn(version);

        when(serverMapper.selectById(20L)).thenReturn(new Server());
        when(versionStorage.exists(version)).thenReturn(false);

        DeployLockService lockService = mock(DeployLockService.class);
        when(lockService.acquire(any(), any(), any(), any())).thenReturn(true);

        DeployService service = new DeployService(taskMapper, itemMapper, appMapper, versionMapper,
                instanceMapper, serverMapper, mock(RemoteChannelFactory.class), mock(JdkResolver.class),
                lockService, mock(DeployWorker.class), versionStorage,
                mock(DataScopeService.class), mock(ThreadPoolTaskExecutor.class));

        assertThrows(BizException.class, () -> service.rollback(1L, 30L));
    }
}
