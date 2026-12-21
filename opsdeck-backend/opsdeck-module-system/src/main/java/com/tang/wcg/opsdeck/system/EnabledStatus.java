package com.tang.wcg.opsdeck.system;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 部门、环境、用户、角色的统一启用状态。
 */
@Getter
public enum EnabledStatus {

    ENABLED,
    DISABLED;

    @EnumValue
    @JsonValue
    private final String code = name();
}