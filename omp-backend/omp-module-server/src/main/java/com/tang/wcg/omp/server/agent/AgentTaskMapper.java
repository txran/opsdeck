package com.tang.wcg.omp.server.agent;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * Agent 任务表数据访问。
 */
@Mapper
public interface AgentTaskMapper extends BaseMapper<AgentTask> {
}
