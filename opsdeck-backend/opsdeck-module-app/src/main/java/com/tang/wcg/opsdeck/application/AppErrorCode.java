package com.tang.wcg.opsdeck.application;

import com.tang.wcg.opsdeck.common.exception.ErrorCode;
import lombok.Getter;

/**
 * 服务模块错误码（3xxxx），与 PRD 异常清单对应，见技术设计 8.5。
 */
@Getter
public enum AppErrorCode implements ErrorCode {

    /** FR-07 */
    APP_CODE_DUPLICATED(30001, "服务编码已存在"),
    APP_NOT_FOUND(30002, "服务不存在"),

    /** FR-08 */
    ONLY_JAR_ALLOWED(30011, "仅支持 jar 文件"),
    /** v0.13：语义由「版本号重复」改为「文件未变化」 */
    VERSION_DUPLICATED(30012, "文件未变化，已存在为 {版本号}#{小版本号}"),
    VERSION_IN_USE(30013, "版本被实例引用，无法删除"),
    VERSION_DISABLED(30014, "该版本已禁用，不能用于新部署"),

    /** EX-03 */
    PORT_OCCUPIED(30021, "端口 {端口} 已被占用"),
    /** EX-04 */
    DISK_SPACE_INSUFFICIENT(30022, "{服务器} 剩余空间不足"),
    /** EX-20 */
    DEFAULT_JDK_MISSING(30023, "{服务器} 未选择默认 JDK"),
    /** EX-08 */
    DEPLOY_IN_PROGRESS(30024, "该实例有进行中的部署任务"),
    /** EX-17 */
    START_CMD_FORBIDDEN_CHAR(30025, "启动命令或参数包含不允许的字符：{字符}"),
    /** EX-11 */
    SERVER_STATUS_UNCONFIRMED(30026, "服务器失联，状态待确认"),
    /** EX-15 */
    INSTANCE_EXISTS(30027, "请先停止或卸载实例"),
    INSTANCE_NOT_FOUND(30028, "实例不存在"),
    INSTANCE_NOT_RUNNING(30029, "实例未在运行"),
    INSTANCE_ALREADY_RUNNING(30030, "实例已在运行");

    private final int code;
    private final String message;

    AppErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
