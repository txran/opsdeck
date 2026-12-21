package com.tang.wcg.opsdeck.server.agent;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.tang.wcg.opsdeck.common.concurrent.ScheduledTaskLock;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HostMetaSyncSchedulerTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, Server.class);
    }

    @Test
    void updates_when_host_info_changed() {
        ServerMapper mapper = mock(ServerMapper.class);
        RemoteChannelFactory factory = mock(RemoteChannelFactory.class);
        RemoteChannel channel = mock(RemoteChannel.class);
        when(factory.open(any(Server.class))).thenReturn(channel);
        when(channel.execute(any())).thenReturn(new ExecResult(0, "x86_64|AlmaLinux 9.9|8\n", "", false));
        HostMetaSyncScheduler scheduler = new HostMetaSyncScheduler(mapper, factory,
                mock(ScheduledTaskLock.class), mock(ThreadPoolTaskExecutor.class));
        Server server = server("aarch64", "old-os", 2);

        scheduler.syncOne(server);

        verify(mapper).update(isNull(), any(Wrapper.class));
    }

    @Test
    void skips_update_when_host_info_unchanged() {
        ServerMapper mapper = mock(ServerMapper.class);
        RemoteChannelFactory factory = mock(RemoteChannelFactory.class);
        RemoteChannel channel = mock(RemoteChannel.class);
        when(factory.open(any(Server.class))).thenReturn(channel);
        when(channel.execute(any())).thenReturn(new ExecResult(0, "x86_64|AlmaLinux 9.9|8\n", "", false));
        HostMetaSyncScheduler scheduler = new HostMetaSyncScheduler(mapper, factory,
                mock(ScheduledTaskLock.class), mock(ThreadPoolTaskExecutor.class));
        Server server = server("x86_64", "AlmaLinux 9.9", 8);

        scheduler.syncOne(server);

        verify(mapper, never()).update(any(), any(Wrapper.class));
    }

    private Server server(String arch, String os, int cores) {
        Server server = new Server();
        server.setId(1L);
        server.setAccessType(AccessType.SSH_PASSWORD);
        server.setCpuArch(arch);
        server.setOsName(os);
        server.setCpuCores(cores);
        return server;
    }
}
