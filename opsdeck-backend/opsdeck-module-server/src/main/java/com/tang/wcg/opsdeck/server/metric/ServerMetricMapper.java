package com.tang.wcg.opsdeck.server.metric;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/**
 * 服务器指标原始值表数据访问。
 */
@Mapper
public interface ServerMetricMapper extends BaseMapper<ServerMetric> {

    /**
     * 保留期清理必须是物理删除：BaseMapper.delete 会走 @TableLogic 变成
     * UPDATE deleted=id，行仍占着磁盘，百万级指标表会无限增长。
     */
    @Delete("DELETE FROM opsdeck_server_metric WHERE collect_time < #{before} LIMIT #{limit}")
    int deleteBefore(@Param("before") LocalDateTime before, @Param("limit") int limit);
}
