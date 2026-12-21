package com.tang.wcg.opsdeck.application.release;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonValue;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 发布记录（表 opsdeck_release_record）。部署、回滚、纳管、启停各写一条。
 * 一期不做操作审计，本表只记录与服务发布相关的事实（PRD v1.1）。
 */
@Getter
@Setter
@TableName("opsdeck_release_record")
public class ReleaseRecord extends BaseEntity {

    /** 归属部门（操作时快照） */
    private Long departmentId;

    /** 归属环境（操作时快照） */
    private Long environmentId;

    private Long serviceId;

    /** 实例 ID；按服务整体操作时可为空 */
    private Long instanceId;

    private Long versionId;

    /** 操作类型 */
    private ActionType actionType;

    /** SUCCESS / FAIL */
    private String result;

    private String failReason;

    /** 操作人（预留） */
    private String operatorName;

    @Getter
    public enum ActionType {
        DEPLOY,
        ROLLBACK,
        ADOPT,
        START,
        STOP,
        RESTART;

        @EnumValue
        @JsonValue
        private final String code = name();
    }
}
