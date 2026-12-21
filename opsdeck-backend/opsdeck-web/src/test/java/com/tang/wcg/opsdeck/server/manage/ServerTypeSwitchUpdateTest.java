package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.metric.MetricService;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Set;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * APP 切 REPO 时 ck_repo_no_jdk 要求 JDK 四列先清空、再改 server_type。
 * 顺序反了就会在 updateById 这一步直接被数据库约束拦下（实测已复现）。
 */
class ServerTypeSwitchUpdateTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Server.class);
    }

    @Test
    void clearsJdkColumnsBeforeChangingTypeToRepo() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        Server existing = new Server();
        existing.setId(10L);
        existing.setServerName("172.16.49.128");
        existing.setHostIp("172.16.49.128");
        existing.setServerType(ServerType.APP);
        existing.setAccessType(AccessType.SSH_PASSWORD);
        existing.setAccessPort(22);
        existing.setSshUser("tang");
        existing.setInstallRoot("/home/tang/opsdeck-services");
        existing.setRepoRoot("/home/tang/opsdeck-repo");
        existing.setJdk21Home("/usr/lib/jvm/jdk-21");
        when(serverMapper.selectById(10L)).thenReturn(existing);
        when(serverMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        DataScopeService scopeService = mock(DataScopeService.class);
        when(scopeService.current()).thenReturn(new DataScope(1L, 1L, Set.of(1L), false));
        ServerService service = new ServerService(serverMapper, mock(RemoteChannelFactory.class),
                List.of(), null, mock(MetricService.class), scopeService, mock(ApplicationEventPublisher.class));
        ServerUpdateRequest request = new ServerUpdateRequest();
        request.setServerName("172.16.49.128");
        request.setHostIp("172.16.49.128");
        request.setServerType(ServerType.REPO);
        request.setAccessPort(22);
        request.setSshUser("tang");
        request.setRepoRoot("/home/tang/opsdeck-repo");

        service.update(10L, request);

        InOrder order = inOrder(serverMapper);
        order.verify(serverMapper).update(isNull(), any(Wrapper.class));
        order.verify(serverMapper).updateById(any(Server.class));
    }

    @Test
    void rejectsAppToRepoWhenInstancesStillExist() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        Server existing = new Server();
        existing.setId(10L);
        existing.setServerName("172.16.49.128");
        existing.setHostIp("172.16.49.128");
        existing.setServerType(ServerType.APP);
        existing.setAccessType(AccessType.SSH_PASSWORD);
        existing.setAccessPort(22);
        existing.setSshUser("tang");
        existing.setInstallRoot("/home/tang/opsdeck-services");
        existing.setRepoRoot("/home/tang/opsdeck-repo");
        when(serverMapper.selectById(10L)).thenReturn(existing);
        when(serverMapper.selectCount(any(Wrapper.class))).thenReturn(0L);

        ServerInstanceStatsProvider stats = new ServerInstanceStatsProvider() {
            @Override
            public ServerInstanceStats stats(Long serverId) {
                return new ServerInstanceStats(2, 1);
            }

            @Override
            public Map<Long, ServerInstanceStats> statsOf(List<Long> serverIds) {
                return Map.of();
            }
        };
        @SuppressWarnings("unchecked")
        ObjectProvider<ServerInstanceStatsProvider> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(stats);

        DataScopeService scopeService2 = mock(DataScopeService.class);
        when(scopeService2.current()).thenReturn(new DataScope(1L, 1L, Set.of(1L), false));
        ServerService service = new ServerService(serverMapper, mock(RemoteChannelFactory.class),
                List.of(), provider, mock(MetricService.class), scopeService2, mock(ApplicationEventPublisher.class));
        ServerUpdateRequest request = new ServerUpdateRequest();
        request.setServerName("172.16.49.128");
        request.setHostIp("172.16.49.128");
        request.setServerType(ServerType.REPO);
        request.setAccessPort(22);
        request.setSshUser("tang");
        request.setRepoRoot("/home/tang/opsdeck-repo");

        assertThrows(RuntimeException.class, () -> service.update(10L, request));
        verify(serverMapper, never()).updateById(any(Server.class));
    }
}
