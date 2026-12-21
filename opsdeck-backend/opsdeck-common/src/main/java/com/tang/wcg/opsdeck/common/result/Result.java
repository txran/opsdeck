package com.tang.wcg.opsdeck.common.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tang.wcg.opsdeck.common.exception.ErrorCode;
import lombok.Getter;

/**
 * 统一返回结构：{ "code": 0, "message": "ok", "data": ... }。
 * 业务错误一律 HTTP 200、code 非 0，前端只判 code；未捕获异常返回 HTTP 500。
 */
@Getter
public class Result<T> {

    /** data 为 null 时不输出该字段，避免前端拿到 "data": null */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private final T data;

    private final int code;
    private final String message;
    private final String traceId;

    private Result(int code, String message, T data, String traceId) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = traceId;
    }

    public static <T> Result<T> ok() {
        return new Result<>(ResultCode.OK.getCode(), ResultCode.OK.getMessage(), null, null);
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(ResultCode.OK.getCode(), ResultCode.OK.getMessage(), data, null);
    }

    public static <T> Result<T> fail(ErrorCode errorCode) {
        return new Result<>(errorCode.getCode(), errorCode.getMessage(), null, null);
    }

    public static <T> Result<T> fail(ErrorCode errorCode, String message) {
        return new Result<>(errorCode.getCode(), message, null, null);
    }

    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null, null);
    }

    /** 失败结果不带数据，这里允许调用方按需要的类型来接：Result.fail(x).withTraceId(t) */
    @SuppressWarnings("unchecked")
    public <R> Result<R> withTraceId(String traceId) {
        return new Result<>(this.code, this.message, (R) this.data, traceId);
    }

    public boolean isOk() {
        return code == ResultCode.OK.getCode();
    }
}
