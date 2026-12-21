package com.tang.wcg.opsdeck.common.result;

import com.tang.wcg.opsdeck.common.exception.ErrorCode;
import lombok.Getter;

/**
 * 通用错误码（1xxxx、5xxxx）。业务错误码放在各自模块的枚举里。
 */
@Getter
public enum ResultCode implements ErrorCode {

    OK(0, "ok"),

    PARAM_ERROR(10001, "参数校验失败"),
    BIZ_ERROR(10002, "业务处理失败"),
    NOT_IMPLEMENTED(10003, "该功能尚未实现"),
    UPLOAD_TOO_LARGE(10004, "上传文件超过大小限制"),

    API_NOT_FOUND(40404, "接口不存在"),
    METHOD_NOT_ALLOWED(40504, "请求方法不支持"),

    SYSTEM_ERROR(50000, "系统异常，请稍后重试"),
    SYSTEM_BUSY(50001, "系统繁忙，请稍后重试"),
    DEPENDENCY_UNAVAILABLE(50002, "依赖服务不可用");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
