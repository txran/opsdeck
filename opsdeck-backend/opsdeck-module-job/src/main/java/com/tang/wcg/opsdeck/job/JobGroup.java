package com.tang.wcg.opsdeck.job;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 定时任务分组，页面按组展示。
 */
@Getter
public enum JobGroup {

    SERVER,
    METRIC,
    INSTANCE,
    AUDIT;

    @EnumValue
    @JsonValue
    private final String code = name();
}
