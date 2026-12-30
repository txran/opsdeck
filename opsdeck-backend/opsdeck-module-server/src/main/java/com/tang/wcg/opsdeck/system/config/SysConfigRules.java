package com.tang.wcg.opsdeck.system.config;

/**
 * 配置值的范围与类型校验（ADR-016：范围写在代码里，不落库）。
 * 周期与开关类配置已迁到 JobScheduleRules（opsdeck-module-job）。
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
            case SysConfigKeys.METRIC_RAW_RETAIN_DAYS -> intRange(text, 1, 90, "原始指标保留天数");
            case SysConfigKeys.METRIC_AGG_RETAIN_DAYS -> intRange(text, 7, 3650, "聚合指标保留天数");
            default -> "未知配置项：" + key;
        };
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
