package com.tang.wcg.opsdeck.common.exception;

/**
 * 错误码。各模块用自己的枚举实现本接口，错误码分段见技术设计 8.1：
 * 1xxxx 通用；2xxxx 服务器模块；3xxxx 服务模块；5xxxx 系统异常。
 */
public interface ErrorCode {

    int getCode();

    String getMessage();

    /** 把消息里的 {占位符} 替换成实际内容，例如「请先为 {服务器} 配置实例安装目录」。 */
    default String format(Object... args) {
        String message = getMessage();
        for (Object arg : args) {
            message = message.replaceFirst("\\{[^}]*}", String.valueOf(arg));
        }
        return message;
    }
}
