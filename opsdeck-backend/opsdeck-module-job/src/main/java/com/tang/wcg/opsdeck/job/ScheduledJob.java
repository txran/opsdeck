package com.tang.wcg.opsdeck.job;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 定时任务配置（表 opsdeck_job，ADR-019）。任务清单由 {@link JobCatalog} 定义，
 * 本表只存启停状态与调度表达式。
 */
@Getter
@Setter
@TableName("opsdeck_job")
public class ScheduledJob extends BaseEntity {

    private String jobKey;
    private String jobName;
    private JobGroup jobGroup;
    private ScheduleType scheduleType;
    private String scheduleExpr;
    private Boolean enabled;
    private String description;
}
