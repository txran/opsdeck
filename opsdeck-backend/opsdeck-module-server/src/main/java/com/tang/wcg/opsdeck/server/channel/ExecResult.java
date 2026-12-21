package com.tang.wcg.opsdeck.server.channel;

/**
 * 一次远程命令的执行结果。
 *
 * @param exitStatus 退出码；超时或连接异常时为 null
 * @param stdout     标准输出
 * @param stderr     标准错误
 * @param timedOut   是否超时
 */
public record ExecResult(Integer exitStatus, String stdout, String stderr, boolean timedOut) {

    public boolean isOk() {
        return !timedOut && exitStatus != null && exitStatus == 0;
    }

    /** 超时或被中断时的结果 */
    public static ExecResult timeout() {
        return new ExecResult(null, "", "", true);
    }
}
