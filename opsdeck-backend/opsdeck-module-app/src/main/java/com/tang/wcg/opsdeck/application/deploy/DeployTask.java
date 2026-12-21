package com.tang.wcg.opsdeck.application.deploy;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonValue;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 部署任务（表 opsdeck_deploy_task，PRD FR-09、FR-13）。一次部署或回滚一个任务，每个实例一个任务项。
 */
@Getter
@Setter
@TableName("opsdeck_deploy_task")
public class DeployTask extends BaseEntity {

    /** 归属部门（创建时快照） */
    private Long departmentId;

    /** 归属环境（创建时快照） */
    private Long environmentId;

    /** 任务编号，展示用 */
    private String taskNo;

    private Long serviceId;

    /** 目标版本 ID */
    private Long versionId;

    /** DEPLOY 部署 / ROLLBACK 回滚 */
    private TaskType taskType;

    private TaskStatus taskStatus;

    /** 操作人（预留，二期登录后填充） */
    private String operatorName;

    /** 实例总数 */
    private Integer totalCount;
    private Integer successCount;
    private Integer failCount;

    private LocalDateTime startTime;
    private LocalDateTime endTime;

    @Getter
    public enum TaskType {
        DEPLOY,
        ROLLBACK;

        @EnumValue
        @JsonValue
        private final String code = name();
    }

    @Getter
    public enum TaskStatus {
        /** 进行中 */
        RUNNING,
        SUCCESS,
        /** 部分失败 */
        PARTIAL_FAIL,
        FAIL,
        /** 平台重启等原因中断，可重试 */
        INTERRUPTED;

        @EnumValue
        @JsonValue
        private final String code = name();

        /** 是否已到终态 */
        public boolean isFinal() {
            return this != RUNNING;
        }
    }
}
