package com.tang.wcg.opsdeck.system.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 配置是运行前置：缺键要在启动时直接失败；坏值要有兜底，不能让任务执行体抛异常。
 */
class SysConfigServiceTest {

    @Test
    void reloadFailsWhenRequiredKeyIsMissing() {
        SysConfigMapper mapper = mock(SysConfigMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(
                row(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "7")));

        SysConfigService service = new SysConfigService(mapper);

        assertThrows(IllegalStateException.class, service::reload);
    }

    @Test
    void getIntFallsBackToSeedDefaultOnBadValue() {
        SysConfigMapper mapper = mock(SysConfigMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(
                row(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "abc"),
                row(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "90")));

        SysConfigService service = new SysConfigService(mapper);
        service.reload();

        assertEquals(7, service.getInt(SysConfigKeys.METRIC_RAW_RETAIN_DAYS));
    }

    private static SysConfig row(String key, String value) {
        SysConfig row = new SysConfig();
        row.setConfigKey(key);
        row.setConfigValue(value);
        row.setValueType("STRING");
        row.setConfigGroup("COMMON");
        row.setEditable(true);
        return row;
    }
}
