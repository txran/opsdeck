package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 接入方式（PRD FR-01、FR-02）。
 */
@Getter
public enum AccessType {

    /** SSH 密码登录 */
    SSH_PASSWORD("SSH 密码"),

    /** SSH 私钥登录 */
    SSH_KEY("SSH 密钥"),

    /** 安装 Agent，由 Agent 向平台注册 */
    AGENT("Agent");

    /** 与数据库存储值一致；接口入参与出参也用这个名字 */
    @EnumValue
    @JsonValue
    private final String code;

    private final String label;

    AccessType(String label) {
        this.code = name();
        this.label = label;
    }

    /** 是否为 SSH 模式（密码或密钥） */
    public boolean isSsh() {
        return this != AGENT;
    }
}
