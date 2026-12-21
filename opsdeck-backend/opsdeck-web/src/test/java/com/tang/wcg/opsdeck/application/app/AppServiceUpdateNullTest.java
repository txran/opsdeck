package com.tang.wcg.opsdeck.application.app;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用 updateById 时 null 字段会被跳过，用户清空 JVM/程序参数后保存不生效。
 * 清空必须走显式 SET col = NULL。
 */
class AppServiceUpdateNullTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, App.class);
    }

    @Test
    void clearsOptionalArgsWithExplicitNullSet() {
        AppMapper appMapper = mock(AppMapper.class);
        App app = new App();
        app.setId(1L);
        app.setServiceCode("demo");
        app.setServiceName("demo");
        when(appMapper.selectById(1L)).thenReturn(app);

        AppService service = new AppService(appMapper, mock(AppVersionMapper.class),
                mock(AppInstanceMapper.class), mock(DataScopeService.class));
        AppUpdateRequest request = new AppUpdateRequest("demo", 8080, AppService.DEFAULT_START_CMD,
                "  ", null, "");

        service.update(1L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<App>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(appMapper).update(isNull(), captor.capture());
        verify(appMapper, never()).updateById(any(App.class));

        LambdaUpdateWrapper<App> wrapper = (LambdaUpdateWrapper<App>) captor.getValue();
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("default_jvm_args"), sqlSet);
        assertTrue(sqlSet.contains("default_prog_args"), sqlSet);
        assertTrue(sqlSet.contains("env_json"), sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(null),
                "空字符串必须转成 NULL 并显式写入");
    }
}