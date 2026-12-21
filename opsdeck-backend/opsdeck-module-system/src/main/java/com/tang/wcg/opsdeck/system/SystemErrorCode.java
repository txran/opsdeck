package com.tang.wcg.opsdeck.system;

import com.tang.wcg.opsdeck.common.exception.ErrorCode;
import lombok.Getter;

/**
 * 权限管理模块错误码（4xxxx）。分段见二期 PRD 9.3。
 */
@Getter
public enum SystemErrorCode implements ErrorCode {

    AUTH_BAD_CREDENTIALS(40001, "用户名或密码错误"),
    AUTH_LOCKED(40002, "账号已锁定，请稍后再试"),
    AUTH_DISABLED(40003, "账号已禁用"),
    AUTH_NO_SCOPE(40004, "没有可用的授权范围"),
    AUTH_SCOPE_INVALID(40005, "部门/环境不属于用户授权范围"),
    MUST_CHANGE_PASSWORD(40006, "请先修改密码"),

    DEPT_CODE_EXISTS(40011, "部门编码已存在"),
    DEPT_HAS_REFERENCES(40012, "部门下存在子部门/环境/用户/数据，不能删除"),

    ENV_CODE_EXISTS(40021, "环境编码或名称在部门内已存在"),
    ENV_HAS_REFERENCES(40022, "环境存在用户授权或业务数据，不能删除"),
    ENV_LAST(40023, "部门至少保留一个环境"),

    USERNAME_EXISTS(40031, "用户名已存在"),
    LAST_SUPER_ADMIN(40032, "至少保留一个启用的超级管理员"),

    ROLE_CODE_EXISTS(40041, "角色编码已存在"),
    ROLE_HAS_USERS(40042, "角色有用户引用，不能删除"),

    PERMISSION_NOT_EDITABLE(40051, "权限不存在或不允许修改"),

    CONTEXT_FORBIDDEN(40301, "当前上下文不允许该操作");

    private final int code;
    private final String message;

    SystemErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}