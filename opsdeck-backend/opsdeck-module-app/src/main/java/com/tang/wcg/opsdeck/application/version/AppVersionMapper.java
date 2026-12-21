package com.tang.wcg.opsdeck.application.version;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AppVersionMapper extends BaseMapper<AppVersion> {

    /**
     * 分配 build_no：事务内取最大值 +1。
     * <p>
     * 故意不过滤 deleted：号段不回收，否则删掉 #2 后再传会重新拿到 2，
     * 新文件覆盖旧 build 的 jar（两条记录指向同一 file_path）。
     * <p>
     * 这里用普通 SELECT：调用方已先用 {@code AppMapper.lockById} 锁住服务行，
     * 同一服务的上传被串行化，空区间上的 MAX ... FOR UPDATE 不会再触发死锁。
     */
    @Select("SELECT COALESCE(MAX(build_no), 0) FROM opsdeck_service_version "
            + "WHERE service_id = #{serviceId} AND version_no = #{versionNo}")
    Integer selectMaxBuildNo(@Param("serviceId") Long serviceId,
                             @Param("versionNo") String versionNo);

    /**
     * 版本库服务器上还挂着多少条版本记录，含逻辑删除的行。
     * <p>
     * 删除版本记录不会删物理文件；即使记录已删，jar 仍可能留在 REPO 上。
     * 删除服务器前必须把这些文件也考虑进去，否则会永久失去平台清理入口。
     */
    @Select("SELECT COUNT(1) FROM opsdeck_service_version WHERE storage_server_id = #{serverId}")
    Long countByStorageServerIncludingDeleted(@Param("serverId") Long serverId);
}
