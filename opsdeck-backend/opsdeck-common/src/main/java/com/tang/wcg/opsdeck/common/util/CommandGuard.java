package com.tang.wcg.opsdeck.common.util;

import java.util.Optional;

/**
 * 命令安全第一层：启动命令、JVM 参数、程序参数的字符黑名单（PRD EX-17、NFR-03）。
 * <p>
 * 这些内容由用户自定义并最终写进服务器上的启动脚本，所以禁止包含会改变 shell 语义的字符。
 * 第二层是 {@link PathUtil} 的路径格式白名单，针对拼入系统命令的动态值。
 */
public final class CommandGuard {

    /** ; | &amp; $ 反引号 &gt; &lt; 以及换行 */
    public static final String FORBIDDEN_CHARS = ";|&$`><\r\n";

    private CommandGuard() {
    }

    /** 返回第一个不允许的字符；全部合法时返回 empty。 */
    public static Optional<Character> findForbidden(String text) {
        if (text == null || text.isEmpty()) {
            return Optional.empty();
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (FORBIDDEN_CHARS.indexOf(c) >= 0) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    /** 把不允许的字符描述出来，用于错误提示，例如「; |」。 */
    public static String describe(char c) {
        return switch (c) {
            case '\r' -> "\\r";
            case '\n' -> "\\n";
            default -> String.valueOf(c);
        };
    }
}
