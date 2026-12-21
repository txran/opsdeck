package com.tang.wcg.opsdeck.system.permission;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 权限树节点（管理页面用，含按钮）。
 */
@Getter
@Setter
public class PermissionVO {

    private Long id;
    private Long parentId;
    private String permCode;
    private String permName;
    private PermissionType permType;
    private String routePath;
    private String component;
    private String icon;
    private Integer sort;
    private Boolean visible;
    private List<PermissionVO> children = new ArrayList<>();
}