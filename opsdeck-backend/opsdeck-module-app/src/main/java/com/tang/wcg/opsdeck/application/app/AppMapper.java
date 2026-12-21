package com.tang.wcg.opsdeck.application.app;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 服务定义表数据访问。
 */
@Mapper
public interface AppMapper extends BaseMapper<App> {

    /**
     * 锁服务行，串行化同一服务的版本上传。
     * <p>
     * 版本号分配与 MD5 查重都在这把锁内完成，避免并发首传时 MAX(build_no)
     * 在空区间上加锁触发死锁，也避免同一文件被并发写成两条记录。
     */
    @Select("SELECT id FROM opsdeck_services WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    Long lockById(@Param("id") Long id);
}
