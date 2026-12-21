package com.tang.wcg.opsdeck.application.deploy;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonValue;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 部署任务项（表 opsdeck_deploy_item）。每个实例一行。
 * <p>
 * 步骤明细不单独建表，以「时间 + 步骤名 + 结果 + 输出」逐行追加到 stepLog。
 */
@Getter
@Setter
@TableName("opsdeck_deploy_item")
public class DeployItem extends BaseEntity {

    private Long taskId;
    private Long serverId;

    /** 作用的实例 ID */
    private Long instanceId;

    private Integer port;

    private ItemStatus itemStatus;

    /** 当前步骤 */
    private String currentStep;

    /** 步骤日志：每步一行，追加写入 */
    private String stepLog;

    /** 失败原因 */
    private String errorMsg;

    private LocalDateTime startTime;
    private LocalDateTime endTime;

    @Getter
    public enum ItemStatus {
        PENDING,
        RUNNING,
        SUCCESS,
        FAIL;

        @EnumValue
        @JsonValue
        private final String code = name();

        /** 是否已到终态 */
        public boolean isFinal() {
            return this == SUCCESS || this == FAIL;
        }
    }

    /**
     * 部署步骤链（技术设计 7.4）。任一步失败进入恢复流程。
     */
    @Getter
    public enum Step {
        STOP_OLD("停止旧实例"),
        BACKUP("备份当前版本"),
        TRANSFER("传输并校验 jar"),
        SCRIPT("生成启动脚本"),
        START("启动"),
        CONFIRM("确认进程存活"),
        RECOVER("恢复原实例");

        @EnumValue
        @JsonValue
        private final String code = name();

        /** 展示名称 */
        private final String label;

        Step(String label) {
            this.label = label;
        }
    }
}
