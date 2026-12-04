package com.tang.wcg.omp.server.metric;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 服务器指标小时聚合表数据访问。
 */
@Mapper
public interface ServerMetricHourlyMapper extends BaseMapper<ServerMetricHourly> {
}
