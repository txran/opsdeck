package com.tang.wcg.opsdeck.system.permission;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 权限（表 opsdeck_permission）。代码定义、启动同步；页面只允许改显示名称/排序/图标。
 */
@Getter
@Setter
@TableName("opsdeck_permission")
public class Permission extends BaseEntity {

    private Long parentId;
    private String permCode;
    private String permName;
    private PermissionType permType;
    private String routePath;
    private String component;
    private String icon;
    private Integer sort;
    private Boolean visible;
    private Boolean builtIn;
}