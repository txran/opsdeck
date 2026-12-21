package com.tang.wcg.opsdeck.application.deploy;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 部署任务项表数据访问。
 */
@Mapper
public interface DeployItemMapper extends BaseMapper<DeployItem> {
}
