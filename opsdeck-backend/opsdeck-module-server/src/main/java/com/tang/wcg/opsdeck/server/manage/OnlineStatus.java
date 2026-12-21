package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 服务器在线状态（PRD FR-03）。
 */
@Getter
public enum OnlineStatus {

    /** 在线 */
    ONLINE("在线"),

    /** SSH 模式：探测失败；或尚未探测 */
    OFFLINE("离线"),

    /** Agent 模式：连续 3 个心跳周期未上报 */
    LOST("失联");

    @EnumValue
    @JsonValue
    private final String code;

    private final String label;

    OnlineStatus(String label) {
        this.code = name();
        this.label = label;
    }
}
