package com.tang.wcg.opsdeck.job;

import com.tang.wcg.opsdeck.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务配置服务：列表、启停、修改调度表达式与 CRON 预览。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduledJobService {

    private final ScheduledJobMapper jobMapper;
    private final ScheduledJobEngine engine;

    public List<JobVO> list() {
        return engine.jobs().stream().map(row -> {
            JobDefinition def = JobCatalog.get(row.getJobKey());
            return new JobVO(
                    row.getId(), row.getJobKey(), row.getJobName(), row.getJobGroup(),
                    row.getScheduleType(), row.getScheduleExpr(), row.getEnabled(),
                    row.getDescription(), def.minSeconds(), def.maxSeconds(),
                    engine.nextFireTime(row));
        }).toList();
    }

    public void setEnabled(Long id, Boolean enabled) {
        if (enabled == null) {
            throw BizException.paramError("启用状态不能为空");
        }
        ScheduledJob row = loadJob(id);
        row.setEnabled(enabled);
        jobMapper.updateById(row);
        engine.reload();
        log.info("定时任务 {} 已{}", row.getJobKey(), enabled ? "启用" : "停用");
    }

    public void updateSchedule(Long id, String scheduleExpr) {
        ScheduledJob row = loadJob(id);
        JobDefinition def = defOf(row);
        String error = JobScheduleRules.validate(def, scheduleExpr);
        if (error != null) {
            throw BizException.paramError(error);
        }
        String expr = scheduleExpr.trim();
        if (def.type() == ScheduleType.INTERVAL) {
            expr = String.valueOf(JobScheduleRules.intervalSeconds(expr));
        }
        row.setScheduleExpr(expr);
        jobMapper.updateById(row);
        engine.reload();
        log.info("定时任务 {} 调度表达式已更新为 {}", row.getJobKey(), expr);
    }

    public List<LocalDateTime> preview(Long id, String scheduleExpr) {
        ScheduledJob row = loadJob(id);
        JobDefinition def = defOf(row);
        String error = JobScheduleRules.validate(def, scheduleExpr);
        if (error != null) {
            throw BizException.paramError(error);
        }
        return JobScheduleRules.preview(def, scheduleExpr.trim(), LocalDateTime.now());
    }

    private ScheduledJob loadJob(Long id) {
        if (id == null) {
            throw BizException.paramError("任务 ID 不能为空");
        }
        ScheduledJob row = jobMapper.selectById(id);
        if (row == null) {
            throw BizException.paramError("定时任务不存在");
        }
        return row;
    }

    private JobDefinition defOf(ScheduledJob row) {
        try {
            return JobCatalog.get(row.getJobKey());
        } catch (IllegalArgumentException e) {
            throw BizException.paramError("未知定时任务：" + row.getJobKey());
        }
    }
}
