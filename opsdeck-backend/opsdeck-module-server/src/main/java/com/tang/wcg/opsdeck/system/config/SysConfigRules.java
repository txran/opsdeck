package com.tang.wcg.opsdeck.system.config;

/**
 * 配置值的范围与类型校验（ADR-016：范围写在代码里，不落库）。
 */
public final class SysConfigRules {

    private SysConfigRules() {
    }

    /** 返回 null 表示合法；否则返回可直接展示给用户的错误消息。 */
    public static String validate(String key, String value) {
        if (key == null || key.isBlank()) {
            return "配置键不能为空";
        }
        if (value == null || value.isBlank()) {
            return "配置值不能为空";
        }
        String text = value.trim();
        return switch (key) {
            case SysConfigKeys.METRIC_COLLECT_ENABLED -> bool(text);
            case SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC -> intRange(text, 10, 3600, "指标采集间隔");
            case SysConfigKeys.METRIC_RAW_RETAIN_DAYS -> intRange(text, 1, 90, "原始指标保留天数");
            case SysConfigKeys.METRIC_AGG_RETAIN_DAYS -> intRange(text, 7, 3650, "聚合指标保留天数");
            case SysConfigKeys.SERVER_PROBE_INTERVAL_SEC -> intRange(text, 10, 600, "服务器探活间隔");
            default -> "未知配置项：" + key;
        };
    }

    private static String bool(String value) {
        return "true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)
                ? null : "布尔配置只能填 true 或 false";
    }

    private static String intRange(String value, int min, int max, String label) {
        try {
            int number = Integer.parseInt(value);
            if (number < min || number > max) {
                return label + "必须在 " + min + "~" + max + " 之间";
            }
            return null;
        } catch (NumberFormatException e) {
            return label + "必须是整数";
        }
    }
}
