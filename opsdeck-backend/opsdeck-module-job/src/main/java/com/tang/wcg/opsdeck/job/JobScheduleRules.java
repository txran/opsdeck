package com.tang.wcg.opsdeck.job;

import org.springframework.scheduling.support.CronExpression;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 调度表达式的校验、兜底与预览。范围写在代码里，不落库（ADR-019）。
 */
public final class JobScheduleRules {

    private static final long MIN_CRON_GAP_SECONDS = 60;

    private JobScheduleRules() {
    }

    /** 返回 null 表示合法；否则返回可直接展示给用户的错误消息。 */
    public static String validate(JobDefinition def, String expr) {
        if (expr == null || expr.isBlank()) {
            return "调度表达式不能为空";
        }
        String text = expr.trim();
        if (def.type() == ScheduleType.INTERVAL) {
            int seconds;
            try {
                seconds = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                return def.name() + "间隔必须是整数秒";
            }
            if (seconds < def.minSeconds() || seconds > def.maxSeconds()) {
                return def.name() + "间隔必须在 " + def.minSeconds() + "~" + def.maxSeconds() + " 秒之间";
            }
            return null;
        }
        CronExpression cron;
        try {
            cron = CronExpression.parse(text);
        } catch (IllegalArgumentException e) {
            return "CRON 表达式格式不正确";
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime first = cron.next(now);
        LocalDateTime second = first == null ? null : cron.next(first);
        if (first == null || second == null) {
            return "CRON 表达式没有可执行的触发时间";
        }
        if (Duration.between(first, second).getSeconds() < MIN_CRON_GAP_SECONDS) {
            return "CRON 相邻两次触发间隔不能小于 " + MIN_CRON_GAP_SECONDS + " 秒";
        }
        return null;
    }

    /** 预览未来的触发时间：CRON 返回 3 次，INTERVAL 返回空列表。 */
    public static List<LocalDateTime> preview(JobDefinition def, String expr, LocalDateTime from) {
        if (def.type() == ScheduleType.INTERVAL) {
            return List.of();
        }
        CronExpression cron = CronExpression.parse(expr.trim());
        List<LocalDateTime> times = new ArrayList<>(3);
        LocalDateTime cursor = from;
        for (int i = 0; i < 3; i++) {
            cursor = cron.next(cursor);
            if (cursor == null) {
                break;
            }
            times.add(cursor);
        }
        return times;
    }

    /** 库里的表达式被手工改坏时回退默认值，保证任务不整体停摆。 */
    public static String effectiveExpr(JobDefinition def, String expr) {
        if (validate(def, expr) == null) {
            return expr.trim();
        }
        return def.defaultExpr();
    }

    public static int intervalSeconds(String expr) {
        return Integer.parseInt(expr.trim());
    }
}
