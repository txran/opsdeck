package com.tang.wcg.opsdeck.system.role;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色权限关系（表 opsdeck_role_permission）。
 */
@Getter
@Setter
@TableName("opsdeck_role_permission")
public class RolePermission extends BaseEntity {

    private Long roleId;
    private Long permissionId;
}