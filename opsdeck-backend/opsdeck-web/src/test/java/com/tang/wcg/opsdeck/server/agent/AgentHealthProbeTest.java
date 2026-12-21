package com.tang.wcg.opsdeck.server.agent;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AgentHealthProbeTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Server.class);
    }

    @Test
    void probeUpdatesDoNotTouchUpdateTimeColumn() {
        ServerMapper serverMapper = mock(ServerMapper.class);
        AgentHealthProbe probe = new AgentHealthProbe(serverMapper, null, null, null, null, null);
        Server server = new Server();
        server.setId(10L);
        server.setServerName("probe");
        server.setAccessType(com.tang.wcg.opsdeck.server.manage.AccessType.AGENT);

        probe.markSuccess(server, "1.0.0");

        verify(serverMapper).update(isNull(), any(Wrapper.class));
        verify(serverMapper, never()).updateById(any(Server.class));
    }

    @Test
    void lostStatusDoesNotDegradeToOfflineOnMoreFailures() {
        assertEquals(OnlineStatus.LOST, AgentHealthProbe.statusAfterFailure(OnlineStatus.LOST, 3));
        assertEquals(OnlineStatus.LOST, AgentHealthProbe.statusAfterFailure(OnlineStatus.ONLINE, 3));
        assertEquals(OnlineStatus.OFFLINE, AgentHealthProbe.statusAfterFailure(OnlineStatus.OFFLINE, 3));
    }
}
