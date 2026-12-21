package com.tang.wcg.opsdeck.system.user;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    @Select("""
            SELECT COUNT(*) FROM opsdeck_user u
            JOIN opsdeck_user_role ur ON ur.user_id = u.id AND ur.deleted = 0
            JOIN opsdeck_role r ON r.id = ur.role_id AND r.deleted = 0
            WHERE u.deleted = 0 AND u.status = 'ENABLED' AND r.role_code = 'SUPER_ADMIN'
            """)
    Long countEnabledSuperAdmins();

    @Select("""
            SELECT COUNT(*) FROM opsdeck_user_role ur
            JOIN opsdeck_role r ON r.id = ur.role_id AND r.deleted = 0
            WHERE ur.deleted = 0 AND ur.user_id = #{userId} AND r.role_code = #{roleCode}
            """)
    Long countUserRole(@Param("userId") Long userId, @Param("roleCode") String roleCode);

    @Select("""
            SELECT DISTINCT u.username FROM opsdeck_user u
            JOIN opsdeck_user_role ur ON ur.user_id = u.id AND ur.deleted = 0
            WHERE u.deleted = 0 AND ur.role_id = #{roleId}
            """)
    List<String> selectUsernamesByRoleId(@Param("roleId") Long roleId);

    @Select("""
            <script>
            SELECT DISTINCT u.username FROM opsdeck_user u
            JOIN opsdeck_user_scope s ON s.user_id = u.id AND s.deleted = 0
            WHERE u.deleted = 0 AND s.department_id IN
            <foreach collection="departmentIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<String> selectUsernamesByDepartments(@Param("departmentIds") Collection<Long> departmentIds);

    @Select("""
            SELECT DISTINCT u.username FROM opsdeck_user u
            JOIN opsdeck_user_scope s ON s.user_id = u.id AND s.deleted = 0
            WHERE u.deleted = 0 AND s.environment_id = #{environmentId}
            """)
    List<String> selectUsernamesByEnvironment(@Param("environmentId") Long environmentId);
}