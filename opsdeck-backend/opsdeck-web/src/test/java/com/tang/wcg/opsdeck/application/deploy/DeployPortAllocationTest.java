package com.tang.wcg.opsdeck.application.deploy;

import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.JdkResolver;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.application.version.VersionStorage;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.server.manage.ServerType;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeployPortAllocationTest {

    @Test
    void picksLowestFreePortSkippingOccupied() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        when(serverMapper.selectById(1L)).thenReturn(appServer(1L, 20000, 29999));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance(1L, 20000), instance(1L, 20002)));
        DeployService service = service(serverMapper, instanceMapper);

        PortAllocationResult result = service.allocatePorts(new PortAllocationRequest(List.of(1L)));

        assertEquals(1, result.items().size());
        assertEquals(20001, result.items().get(0).port());
        assertNull(result.items().get(0).error());
    }

    @Test
    void allocatesIndependentlyPerServer() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        when(serverMapper.selectById(1L)).thenReturn(appServer(1L, 20000, 29999));
        when(serverMapper.selectById(2L)).thenReturn(appServer(2L, 20000, 29999));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance(1L, 20000)));
        DeployService service = service(serverMapper, instanceMapper);

        PortAllocationResult result = service.allocatePorts(new PortAllocationRequest(List.of(1L, 2L)));

        assertEquals(20001, result.items().get(0).port());
        assertEquals(20000, result.items().get(1).port());
    }

    @Test
    void reportsExhaustedPool() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        when(serverMapper.selectById(1L)).thenReturn(appServer(1L, 20000, 20001));
        when(instanceMapper.selectList(any())).thenReturn(List.of(instance(1L, 20000), instance(1L, 20001)));
        DeployService service = service(serverMapper, instanceMapper);

        PortAllocationResult result = service.allocatePorts(new PortAllocationRequest(List.of(1L)));

        assertNull(result.items().get(0).port());
        assertNotNull(result.items().get(0).error());
        assertTrue(result.items().get(0).error().contains("耗尽"));
    }

    @Test
    void rejectsRepoAndUnconfiguredPool() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        Server repo = appServer(1L, null, null);
        repo.setServerType(ServerType.REPO);
        when(serverMapper.selectById(1L)).thenReturn(repo);
        when(serverMapper.selectById(2L)).thenReturn(appServer(2L, null, null));
        when(instanceMapper.selectList(any())).thenReturn(List.of());
        DeployService service = service(serverMapper, instanceMapper);

        PortAllocationResult result = service.allocatePorts(new PortAllocationRequest(List.of(1L, 2L)));

        assertNotNull(result.items().get(0).error());
        assertNull(result.items().get(0).port());
        assertNotNull(result.items().get(1).error());
        assertNull(result.items().get(1).port());
    }

    @Test
    void deduplicatesServerIds() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        when(serverMapper.selectById(1L)).thenReturn(appServer(1L, 20000, 29999));
        when(instanceMapper.selectList(any())).thenReturn(List.of());
        DeployService service = service(serverMapper, instanceMapper);

        PortAllocationResult result = service.allocatePorts(new PortAllocationRequest(List.of(1L, 1L)));

        assertEquals(1, result.items().size());
        assertEquals(20000, result.items().get(0).port());
    }

    private static DeployService service(ServerMapper serverMapper, AppInstanceMapper instanceMapper) {
        DataScopeService scopeService = mock(DataScopeService.class);
        when(scopeService.current()).thenReturn(new DataScope(1L, 1L, Set.of(1L), false));
        return new DeployService(mock(DeployTaskMapper.class), mock(DeployItemMapper.class), mock(AppMapper.class),
                mock(AppVersionMapper.class), instanceMapper, serverMapper, mock(RemoteChannelFactory.class),
                mock(JdkResolver.class), mock(DeployLockService.class), mock(DeployWorker.class),
                mock(VersionStorage.class), scopeService, mock(ThreadPoolTaskExecutor.class));
    }

    private static Server appServer(Long id, Integer start, Integer end) {
        Server server = new Server();
        server.setId(id);
        server.setServerName("app-" + id);
        server.setHostIp("10.0.0." + id);
        server.setServerType(ServerType.APP);
        server.setAccessType(AccessType.SSH_PASSWORD);
        server.setAccessPort(22);
        server.setOnlineStatus(com.tang.wcg.opsdeck.server.manage.OnlineStatus.ONLINE);
        server.setInstallRoot("/opt/opsdeck");
        server.setDepartmentId(1L);
        server.setEnvironmentId(1L);
        server.setServicePortStart(start);
        server.setServicePortEnd(end);
        return server;
    }

    private static AppInstance instance(Long serverId, int port) {
        AppInstance instance = new AppInstance();
        instance.setServerId(serverId);
        instance.setPort(port);
        return instance;
    }
}
