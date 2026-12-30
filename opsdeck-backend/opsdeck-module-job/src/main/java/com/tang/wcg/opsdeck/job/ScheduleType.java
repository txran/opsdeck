package com.tang.wcg.opsdeck.job;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 定时任务调度类型：固定间隔（秒）或 6 段 Spring cron 表达式。
 */
@Getter
public enum ScheduleType {

    INTERVAL,
    CRON;

    @EnumValue
    @JsonValue
    private final String code = name();
}
