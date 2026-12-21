package com.tang.wcg.opsdeck.system.permission;

import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 登录后下发给前端的菜单节点（只含目录和菜单）。
 */
@Getter
@Setter
public class MenuVO {

    private String code;
    private String name;
    private PermissionType type;
    private String routePath;
    private String icon;
    private Integer sort;
    private List<MenuVO> children = new ArrayList<>();
}