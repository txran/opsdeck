package com.tang.wcg.opsdeck.server.metric;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/**
 * 服务器指标小时聚合表数据访问。
 */
@Mapper
public interface ServerMetricHourlyMapper extends BaseMapper<ServerMetricHourly> {

    /** 同 ServerMetricMapper：保留期清理走物理 DELETE，避免逻辑删除行无限堆积。 */
    @Delete("DELETE FROM opsdeck_server_metric_hourly WHERE stat_hour < #{before} LIMIT #{limit}")
    int deleteBefore(@Param("before") LocalDateTime before, @Param("limit") int limit);
}
