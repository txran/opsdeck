package com.tang.wcg.opsdeck.common.util;

import java.util.regex.Pattern;

/**
 * 命令安全第二层：拼入系统命令的动态值（路径、端口、参数）的格式白名单与转义（技术设计 7.1）。
 * <p>
 * 两层校验都通过之后，再统一用 {@link #shellQuote} 加单引号。
 */
public final class PathUtil {

    /** 绝对路径：以 / 开头，只允许字母、数字、/ . - _，不允许出现 .. 与连续斜杠 */
    private static final Pattern SAFE_ABSOLUTE_PATH = Pattern.compile("^/[A-Za-z0-9._/-]*$");

    /** 路径片段：服务编码、版本号这类，只允许字母、数字、. - _ */
    private static final Pattern SAFE_SEGMENT = Pattern.compile("^[A-Za-z0-9._-]+$");

    public static final int MAX_PATH_LENGTH = 255;

    private PathUtil() {
    }

    /** 是否为安全的绝对路径，例如 /data/apps/order-svc/8080。 */
    public static boolean isSafeAbsolutePath(String path) {
        if (path == null || path.length() > MAX_PATH_LENGTH || path.contains("//")) {
            return false;
        }
        if (!SAFE_ABSOLUTE_PATH.matcher(path).matches()) {
            return false;
        }
        return !hasParentReference(path);
    }

    /** 是否为安全的路径片段（不含斜杠），例如 order-svc、1.0.0。 */
    public static boolean isSafeSegment(String segment) {
        if (segment == null || segment.isEmpty() || segment.length() > 128) {
            return false;
        }
        if (!SAFE_SEGMENT.matcher(segment).matches()) {
            return false;
        }
        return !".".equals(segment) && !"..".equals(segment);
    }

    /**
     * 把扫描到的 java 可执行文件路径还原成 JAVA_HOME。
     * 兼容 .../bin/java 与 .../jre/bin/java 两种布局；传入的已经是目录时原样返回。
     */
    public static String javaHome(String jdkPath) {
        if (jdkPath == null || jdkPath.isBlank()) {
            return "";
        }
        String path = jdkPath.trim();
        if (path.endsWith("/jre/bin/java")) {
            return path.substring(0, path.length() - "/jre/bin/java".length());
        }
        if (path.endsWith("/bin/java")) {
            return path.substring(0, path.length() - "/bin/java".length());
        }
        return path;
    }

    /** 去掉末尾多余的斜杠；根目录 / 保持不变。 */
    public static String normalizeDir(String dir) {
        if (dir == null || dir.length() <= 1) {
            return dir;
        }
        String result = dir;
        while (result.length() > 1 && result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 单引号包裹并转义，用于把已经通过校验的值拼进 shell 命令。
     * 例如 a'b → 'a'"'"'b'
     */
    public static String shellQuote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    private static boolean hasParentReference(String path) {
        for (String part : path.split("/")) {
            if ("..".equals(part)) {
                return true;
            }
        }
        return false;
    }
}
