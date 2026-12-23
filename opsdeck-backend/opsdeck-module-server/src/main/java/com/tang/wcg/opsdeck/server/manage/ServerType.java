package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 服务器角色（ADR-014）：APP 承载服务进程，REPO 存放版本库制品。
 */
@Getter
public enum ServerType {

    APP("运行节点"),
    REPO("制品库");

    @EnumValue
    @JsonValue
    private final String code;

    private final String label;

    ServerType(String label) {
        this.code = name();
        this.label = label;
    }
}
