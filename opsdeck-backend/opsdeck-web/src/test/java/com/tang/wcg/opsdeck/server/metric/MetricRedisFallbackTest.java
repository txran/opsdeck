package com.tang.wcg.opsdeck.server.metric;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.wcg.opsdeck.common.util.RedisUtil;
import com.tang.wcg.opsdeck.system.config.SysConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 指标缓存只是加速层：Redis 故障时应回退查库，不能让服务器列表/看板一起不可用。
 */
class MetricRedisFallbackTest {

    @Test
    void fallsBackToDatabaseWhenRedisReadFails() {
        ServerMetricMapper metricMapper = mock(ServerMetricMapper.class);
        ServerMetric row = new ServerMetric();
        row.setServerId(1L);
        row.setCpuUsage(new BigDecimal("12.5"));
        row.setMemUsage(new BigDecimal("30.0"));
        row.setCollectTime(LocalDateTime.now().withNano(0));
        when(metricMapper.selectList(any())).thenReturn(List.of(row));

        RedisUtil redis = mock(RedisUtil.class);
        when(redis.get(anyString())).thenThrow(new RedisConnectionFailureException("redis down"));

        MetricService service = new MetricService(metricMapper, mock(ServerMetricHourlyMapper.class),
                mock(SysConfigService.class), redis, new ObjectMapper().findAndRegisterModules());

        Map<Long, MetricLatest> result = service.latestOf(List.of(1L));

        assertTrue(result.containsKey(1L));
        assertEquals(0, new BigDecimal("12.5").compareTo(result.get(1L).cpuUsage()));
    }
}