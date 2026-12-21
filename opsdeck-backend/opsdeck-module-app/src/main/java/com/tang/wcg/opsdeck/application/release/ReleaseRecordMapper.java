package com.tang.wcg.opsdeck.application.release;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 发布记录表数据访问。
 */
@Mapper
public interface ReleaseRecordMapper extends BaseMapper<ReleaseRecord> {
}
