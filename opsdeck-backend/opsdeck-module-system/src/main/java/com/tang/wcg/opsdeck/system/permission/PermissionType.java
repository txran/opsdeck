package com.tang.wcg.opsdeck.system.permission;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 权限节点类型：目录 / 菜单 / 按钮。
 */
@Getter
public enum PermissionType {

    DIR,
    MENU,
    BUTTON;

    @EnumValue
    @JsonValue
    private final String code = name();
}