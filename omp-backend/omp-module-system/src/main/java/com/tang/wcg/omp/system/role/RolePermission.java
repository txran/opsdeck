package com.tang.wcg.omp.system.role;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色权限关系（表 omp_role_permission）。
 */
@Getter
@Setter
@TableName("omp_role_permission")
public class RolePermission extends BaseEntity {

    private Long roleId;
    private Long permissionId;
}