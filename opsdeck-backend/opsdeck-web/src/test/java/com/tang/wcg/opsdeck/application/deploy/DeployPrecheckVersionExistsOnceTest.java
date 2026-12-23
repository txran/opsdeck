package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.JdkResolver;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.application.version.VersionStorage;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.server.manage.ServerType;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 版本文件是否存在与部署目标无关；批量预检只应查一次，不能每个目标一次 SSH + md5sum。
 */
class DeployPrecheckVersionExistsOnceTest {

    @Test
    void checksVersionFileOnceForAllTargets() {
        DeployTaskMapper taskMapper = mock(DeployTaskMapper.class);
        DeployItemMapper itemMapper = mock(DeployItemMapper.class);
        AppMapper appMapper = mock(AppMapper.class);
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        ServerMapper serverMapper = mock(ServerMapper.class);
        VersionStorage versionStorage = mock(VersionStorage.class);

        App app = new App();
        app.setId(10L);
        app.setServiceCode("demo");
        app.setDepartmentId(1L);
        app.setEnvironmentId(1L);
        when(appMapper.selectById(10L)).thenReturn(app);

        DataScopeService scopeService = mock(DataScopeService.class);
        when(scopeService.current()).thenReturn(new DataScope(1L, 1L, Set.of(1L), false));

        AppVersion version = new AppVersion();
        version.setId(30L);
        version.setServiceId(10L);
        version.setFileSize(1024L);
        when(versionMapper.selectById(30L)).thenReturn(version);
        when(versionStorage.exists(version)).thenReturn(false);

        Server first = appServer(1L, "app-1");
        Server second = appServer(2L, "app-2");
        when(serverMapper.selectById(1L)).thenReturn(first);
        when(serverMapper.selectById(2L)).thenReturn(second);

        DeployService service = new DeployService(taskMapper, itemMapper, appMapper, versionMapper,
                instanceMapper, serverMapper, mock(RemoteChannelFactory.class), mock(JdkResolver.class),
                mock(DeployLockService.class), mock(DeployWorker.class), versionStorage,
                scopeService, mock(ThreadPoolTaskExecutor.class));

        service.precheck(new DeployPrecheckRequest(10L, 30L, List.of(
                new DeployItemRequest(null, 1L, 20000, null, null, null, null, null),
                new DeployItemRequest(null, 2L, 20001, null, null, null, null, null))));

        verify(versionStorage, times(1)).exists(version);
    }

    private static Server appServer(Long id, String name) {
        Server server = new Server();
        server.setId(id);
        server.setServerName(name);
        server.setHostIp("10.0.0." + id);
        server.setServerType(ServerType.APP);
        server.setOnlineStatus(OnlineStatus.ONLINE);
        server.setInstallRoot("/opt/opsdeck");
        server.setServicePortStart(20000);
        server.setServicePortEnd(29999);
        server.setDepartmentId(1L);
        server.setEnvironmentId(1L);
        return server;
    }
}