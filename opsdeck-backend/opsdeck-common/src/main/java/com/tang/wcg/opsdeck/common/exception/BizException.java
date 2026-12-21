package com.tang.wcg.opsdeck.common.exception;

import com.tang.wcg.opsdeck.common.result.ResultCode;
import lombok.Getter;

import java.io.Serial;

/**
 * 业务异常：带错误码，由全局处理器转成统一返回结构（HTTP 200、code 非 0）。
 * <p>
 * 用法：
 * <pre>
 * throw new BizException(ServerErrorCode.SERVER_NAME_DUPLICATED);
 * throw new BizException(ServerErrorCode.INSTALL_ROOT_MISSING.format("web-01"));
 * </pre>
 */
@Getter
public class BizException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int code;

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public BizException(ErrorCode errorCode) {
        this(errorCode.getCode(), errorCode.getMessage());
    }

    /** 消息已经带上了具体内容（例如替换了占位符），错误码仍取枚举里的。 */
    public BizException(ErrorCode errorCode, String message) {
        this(errorCode.getCode(), message);
    }

    public static BizException paramError(String message) {
        return new BizException(ResultCode.PARAM_ERROR, message);
    }

    public static BizException notImplemented(String what) {
        return new BizException(ResultCode.NOT_IMPLEMENTED, what + "尚未实现");
    }
}
