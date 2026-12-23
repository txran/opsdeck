package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.metric.MetricService;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ServerPortPoolServiceTest {

    @Test
    void rejectsAppUpdateWithoutPortPool() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        Server existing = appServer();
        when(serverMapper.selectById(10L)).thenReturn(existing);
        when(serverMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        ServerService service = service(serverMapper);
        ServerUpdateRequest request = appUpdateRequest();

        assertThrows(BizException.class, () -> service.update(10L, request));
        verify(serverMapper, never()).updateById(any(Server.class));
    }

    @Test
    void writesPortPoolWhenUpdatingApp() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        Server existing = appServer();
        when(serverMapper.selectById(10L)).thenReturn(existing);
        when(serverMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        ServerService service = service(serverMapper);
        ServerUpdateRequest request = appUpdateRequest();
        request.setServicePortStart(20000);
        request.setServicePortEnd(29999);

        service.update(10L, request);

        ArgumentCaptor<Server> captor = ArgumentCaptor.forClass(Server.class);
        verify(serverMapper).updateById(captor.capture());
        assertEquals(20000, captor.getValue().getServicePortStart());
        assertEquals(29999, captor.getValue().getServicePortEnd());
    }

    @Test
    void requiresPortPoolWhenSwitchingRepoToApp() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        Server existing = appServer();
        existing.setServerType(ServerType.REPO);
        existing.setRepoRoot("/data/opsdeck-repo");
        existing.setServicePortStart(null);
        existing.setServicePortEnd(null);
        when(serverMapper.selectById(10L)).thenReturn(existing);
        when(serverMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        ServerService service = service(serverMapper);
        ServerUpdateRequest request = appUpdateRequest();
        request.setServerType(ServerType.APP);

        assertThrows(BizException.class, () -> service.update(10L, request));
        verify(serverMapper, never()).updateById(any(Server.class));
    }

    private static ServerService service(ServerMapper serverMapper) {
        DataScopeService scopeService = mock(DataScopeService.class);
        when(scopeService.current()).thenReturn(new DataScope(1L, 1L, Set.of(1L), false));
        return new ServerService(serverMapper, mock(RemoteChannelFactory.class), List.of(), null,
                mock(MetricService.class), scopeService, mock(ApplicationEventPublisher.class));
    }

    private static Server appServer() {
        Server server = new Server();
        server.setId(10L);
        server.setServerName("app-1");
        server.setHostIp("10.0.0.1");
        server.setServerType(ServerType.APP);
        server.setAccessType(AccessType.SSH_PASSWORD);
        server.setAccessPort(22);
        server.setSshUser("root");
        server.setInstallRoot("/opt/opsdeck");
        server.setServicePortStart(20000);
        server.setServicePortEnd(29999);
        return server;
    }

    private static ServerUpdateRequest appUpdateRequest() {
        ServerUpdateRequest request = new ServerUpdateRequest();
        request.setServerName("app-1");
        request.setHostIp("10.0.0.1");
        request.setServerType(ServerType.APP);
        request.setAccessPort(22);
        request.setSshUser("root");
        request.setInstallRoot("/opt/opsdeck");
        return request;
    }
}
