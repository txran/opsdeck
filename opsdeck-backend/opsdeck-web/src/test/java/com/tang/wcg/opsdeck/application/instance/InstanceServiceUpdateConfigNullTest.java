package com.tang.wcg.opsdeck.application.instance;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.app.AppService;
import com.tang.wcg.opsdeck.application.release.ReleaseRecordService;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 实例配置里的可选参数同样要支持清空，不能因为 updateById 跳过 null 而保留旧值。
 */
class InstanceServiceUpdateConfigNullTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AppInstance.class);
    }

    @Test
    void clearsOptionalConfigWithExplicitNullSet() {
        AppInstanceMapper instanceMapper = mock(AppInstanceMapper.class);
        AppInstance instance = new AppInstance();
        instance.setId(1L);
        instance.setServerId(2L);
        when(instanceMapper.selectById(1L)).thenReturn(instance);

        InstanceService service = new InstanceService(instanceMapper, mock(AppMapper.class),
                mock(AppVersionMapper.class), mock(ServerMapper.class), mock(AppService.class),
                mock(RemoteChannelFactory.class), mock(InstanceOperator.class), mock(JdkResolver.class),
                mock(ReleaseRecordService.class), mock(com.tang.wcg.opsdeck.system.scope.DataScopeService.class),
                mock(ThreadPoolTaskExecutor.class));

        service.updateConfig(1L, new InstanceConfigRequest(null, " ", null, "", "  "));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<AppInstance>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(instanceMapper).update(isNull(), captor.capture());
        verify(instanceMapper, never()).updateById(any(AppInstance.class));

        LambdaUpdateWrapper<AppInstance> wrapper = (LambdaUpdateWrapper<AppInstance>) captor.getValue();
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("start_cmd"), sqlSet);
        assertTrue(sqlSet.contains("jvm_args"), sqlSet);
        assertTrue(sqlSet.contains("prog_args"), sqlSet);
        assertTrue(sqlSet.contains("env_json"), sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(null),
                "空字符串必须转成 NULL 并显式写入");
    }
}