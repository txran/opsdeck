package com.tang.wcg.opsdeck.agent;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 极简日志。Agent 跑在 systemd 下，输出到 journald / stdout 即可，不引入日志框架。
 */
public final class Log {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Log() {
    }

    public static void info(String message) {
        System.out.println(LocalDateTime.now().format(FORMAT) + " INFO  " + message);
    }

    public static void warn(String message) {
        System.out.println(LocalDateTime.now().format(FORMAT) + " WARN  " + message);
    }

    public static void error(String message) {
        System.err.println(LocalDateTime.now().format(FORMAT) + " ERROR " + message);
    }

    public static void error(String message, Throwable e) {
        System.err.println(LocalDateTime.now().format(FORMAT) + " ERROR " + message + "：" + e);
    }
}
