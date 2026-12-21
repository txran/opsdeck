package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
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
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 创建部署任务时不能提前把实例的 version_id 改成目标版本：
 * 部署失败并恢复旧实例后，库里的版本要仍然指向实际运行的那一份。
 */
class DeployCreateKeepsOldVersionTest {

    @Test
    void doesNotPointInstanceAtTargetVersionBeforeDeploySucceeds() {
        DeployTaskMapper taskMapper = mock(DeployTaskMapper.class);
        DeployItemMapper itemMapper = mock(DeployItemMapper.class);
        AppMapper appMapper = mock(AppMapper.class);
        AppVersionMapper versionMapper = mock(AppVersionMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        ServerMapper serverMapper = mock(ServerMapper.class);
        VersionStorage versionStorage = mock(VersionStorage.class);
        DeployLockService lockService = mock(DeployLockService.class);
        when(lockService.acquire(any(), any(), any(), any())).thenReturn(true);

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
        version.setEnabled(true);
        version.setFileSize(1024L);
        when(versionMapper.selectById(30L)).thenReturn(version);
        when(versionStorage.exists(version)).thenReturn(true);

        AppInstance instance = new AppInstance();
        instance.setId(5L);
        instance.setServiceId(10L);
        instance.setServerId(20L);
        instance.setPort(8080);
        instance.setVersionId(99L);
        instance.setDepartmentId(1L);
        instance.setEnvironmentId(1L);
        instance.setJdkPath("/usr/lib/jvm/jdk-21");
        when(instanceMapper.selectById(5L)).thenReturn(instance);

        Server server = new Server();
        server.setId(20L);
        server.setServerName("app-1");
        server.setHostIp("10.0.0.1");
        server.setServerType(ServerType.APP);
        server.setOnlineStatus(OnlineStatus.ONLINE);
        server.setInstallRoot("/opt/opsdeck");
        server.setDepartmentId(1L);
        server.setEnvironmentId(1L);
        when(serverMapper.selectById(20L)).thenReturn(server);

        DeployService service = new DeployService(taskMapper, itemMapper, appMapper, versionMapper,
                instanceMapper, serverMapper, mock(RemoteChannelFactory.class), mock(JdkResolver.class),
                lockService, mock(DeployWorker.class), versionStorage,
                scopeService, mock(ThreadPoolTaskExecutor.class));

        DeployCreateRequest request = new DeployCreateRequest(10L, 30L,
                List.of(new DeployItemRequest(5L, null, null, null, null, null, null, null)));
        service.create(request);

        ArgumentCaptor<AppInstance> captor = ArgumentCaptor.forClass(AppInstance.class);
        verify(instanceMapper).updateById(captor.capture());
        assertNull(captor.getValue().getVersionId(),
                "创建任务时不能改 version_id，否则失败恢复后库里的版本会指错");
        assertEquals(AppInstance.InstanceStatus.DEPLOYING, captor.getValue().getInstStatus());
    }
}