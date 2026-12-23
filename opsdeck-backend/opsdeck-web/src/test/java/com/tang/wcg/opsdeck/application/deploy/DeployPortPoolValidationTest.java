package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.JdkResolver;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.application.version.VersionStorage;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.AccessType;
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeployPortPoolValidationTest {

    @Test
    void createRejectsNewInstancePortOutsidePool() {
        Fixture f = new Fixture(20000, 29999, OnlineStatus.ONLINE);
        DeployCreateRequest request = new DeployCreateRequest(10L, 30L,
                List.of(new DeployItemRequest(null, 20L, 8080, null, null, null, null, null)));

        BizException error = assertThrows(BizException.class, () -> f.service.create(request));
        assertTrue(error.getMessage().contains("端口池"), error.getMessage());
    }

    @Test
    void precheckReportsNewInstancePortOutsidePool() {
        Fixture f = new Fixture(20000, 29999, OnlineStatus.ONLINE);
        DeployPrecheckResult result = f.service.precheck(new DeployPrecheckRequest(10L, 30L,
                List.of(new DeployItemRequest(null, 20L, 8080, null, null, null, null, null))));

        assertFalse(result.passed());
        assertTrue(result.items().get(0).errors().stream().anyMatch(e -> e.contains("端口池")));
    }

    @Test
    void existingInstanceIsNotLimitedByCurrentPool() {
        Fixture f = new Fixture(20000, 29999, OnlineStatus.OFFLINE);
        AppInstance instance = new AppInstance();
        instance.setId(5L);
        instance.setServiceId(10L);
        instance.setServerId(20L);
        instance.setPort(8080);
        instance.setDepartmentId(1L);
        instance.setEnvironmentId(1L);
        when(f.instanceMapper.selectById(5L)).thenReturn(instance);

        DeployPrecheckResult result = f.service.precheck(new DeployPrecheckRequest(10L, 30L,
                List.of(new DeployItemRequest(5L, null, null, null, null, null, null, null))));

        assertTrue(result.items().get(0).errors().stream().noneMatch(e -> e.contains("端口池")));
    }

    private static final class Fixture {
        final ServerMapper serverMapper = mock(ServerMapper.class);
        final AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        final DeployService service;

        Fixture(Integer start, Integer end, OnlineStatus status) {
            AppMapper appMapper = mock(AppMapper.class);
            AppVersionMapper versionMapper = mock(AppVersionMapper.class);
            VersionStorage versionStorage = mock(VersionStorage.class);
            DataScopeService scopeService = mock(DataScopeService.class);
            when(scopeService.current()).thenReturn(new DataScope(1L, 1L, Set.of(1L), false));

            App app = new App();
            app.setId(10L);
            app.setServiceCode("demo");
            app.setDepartmentId(1L);
            app.setEnvironmentId(1L);
            when(appMapper.selectById(10L)).thenReturn(app);

            AppVersion version = new AppVersion();
            version.setId(30L);
            version.setServiceId(10L);
            version.setEnabled(true);
            version.setFileSize(1024L);
            when(versionMapper.selectById(30L)).thenReturn(version);
            when(versionStorage.exists(version)).thenReturn(true);

            Server server = new Server();
            server.setId(20L);
            server.setServerName("app-1");
            server.setHostIp("10.0.0.1");
            server.setServerType(ServerType.APP);
            server.setAccessType(AccessType.SSH_PASSWORD);
            server.setAccessPort(22);
            server.setOnlineStatus(status);
            server.setInstallRoot("/opt/opsdeck");
            server.setServicePortStart(start);
            server.setServicePortEnd(end);
            server.setDepartmentId(1L);
            server.setEnvironmentId(1L);
            when(serverMapper.selectById(20L)).thenReturn(server);
            when(instanceMapper.selectList(any())).thenReturn(List.of());

            service = new DeployService(mock(DeployTaskMapper.class), mock(DeployItemMapper.class), appMapper,
                    versionMapper, instanceMapper, serverMapper, mock(RemoteChannelFactory.class),
                    mock(JdkResolver.class), mock(DeployLockService.class), mock(DeployWorker.class),
                    versionStorage, scopeService, mock(ThreadPoolTaskExecutor.class));
        }
    }
}
