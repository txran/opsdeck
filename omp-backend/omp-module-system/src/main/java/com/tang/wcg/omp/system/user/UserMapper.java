package com.tang.wcg.omp.system.user;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    @Select("""
            SELECT COUNT(*) FROM omp_user u
            JOIN omp_user_role ur ON ur.user_id = u.id AND ur.deleted = 0
            JOIN omp_role r ON r.id = ur.role_id AND r.deleted = 0
            WHERE u.deleted = 0 AND u.status = 'ENABLED' AND r.role_code = 'SUPER_ADMIN'
            """)
    Long countEnabledSuperAdmins();

    @Select("""
            SELECT COUNT(*) FROM omp_user_role ur
            JOIN omp_role r ON r.id = ur.role_id AND r.deleted = 0
            WHERE ur.deleted = 0 AND ur.user_id = #{userId} AND r.role_code = #{roleCode}
            """)
    Long countUserRole(@Param("userId") Long userId, @Param("roleCode") String roleCode);
}