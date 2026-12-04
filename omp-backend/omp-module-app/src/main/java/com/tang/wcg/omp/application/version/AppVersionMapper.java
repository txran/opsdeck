package com.tang.wcg.omp.application.version;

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
     */
    @Select("SELECT COALESCE(MAX(build_no), 0) FROM omp_service_version "
            + "WHERE service_id = #{serviceId} AND version_no = #{versionNo} FOR UPDATE")
    Integer selectMaxBuildNoForUpdate(@Param("serviceId") Long serviceId,
                                      @Param("versionNo") String versionNo);

    /** 同一服务内是否存在相同 MD5 的有效版本（挡手滑重复上传） */
    @Select("SELECT COUNT(1) FROM omp_service_version "
            + "WHERE service_id = #{serviceId} AND file_md5 = #{fileMd5} AND deleted = 0")
    Long countByMd5(@Param("serviceId") Long serviceId, @Param("fileMd5") String fileMd5);
}
