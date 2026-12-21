package com.tang.wcg.opsdeck.system.role;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色（表 opsdeck_role）。全局生效，不随部门/环境变化。
 */
@Getter
@Setter
@TableName("opsdeck_role")
public class Role extends BaseEntity {

    private String roleCode;
    private String roleName;
    private String roleDesc;

    /** 1 = 内置角色，不可删除、不可改编码、不可禁用 */
    private Boolean builtIn;

    private Integer sort;
    private EnabledStatus status;
}