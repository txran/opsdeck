package com.tang.wcg.opsdeck.system.permission;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PermissionMapper extends BaseMapper<Permission> {

    @Select("""
            SELECT DISTINCT p.perm_code FROM opsdeck_permission p
            JOIN opsdeck_role_permission rp ON rp.permission_id = p.id AND rp.deleted = 0
            JOIN opsdeck_user_role ur ON ur.role_id = rp.role_id AND ur.deleted = 0
            JOIN opsdeck_role r ON r.id = ur.role_id AND r.deleted = 0 AND r.status = 'ENABLED'
            WHERE ur.user_id = #{userId} AND p.deleted = 0
            """)
    List<String> selectCodesByUserId(@Param("userId") Long userId);
}