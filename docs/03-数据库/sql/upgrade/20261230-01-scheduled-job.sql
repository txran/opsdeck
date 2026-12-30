-- ----------------------------------------------------------------------------
-- 定时任务独立模块（表设计 v1.6.0 / ADR-019）
-- 说明：
--   1. 新增 opsdeck_job，预置 8 个系统定时任务的启停与调度表达式。
--   2. 删除 opsdeck_sys_config 中已迁移到定时任务表的 3 个调度键。
--   3. 系统尚未上线，不做旧值迁移；原调过的采集间隔/探活间隔按预置默认值生效。
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS opsdeck_job (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID, 1~999预留给脚本预置项)',
    job_key              VARCHAR(64)   NOT NULL COMMENT '任务键(代码注册, 如 server-probe)',
    job_name             VARCHAR(64)   NOT NULL COMMENT '任务名称',
    job_group            VARCHAR(32)   NOT NULL COMMENT '分组: SERVER/METRIC/INSTANCE/AUDIT',
    schedule_type        VARCHAR(16)   NOT NULL COMMENT '调度类型: INTERVAL/CRON',
    schedule_expr        VARCHAR(64)   NOT NULL COMMENT '调度表达式: INTERVAL为秒数, CRON为6段表达式',
    enabled              TINYINT       NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    description          VARCHAR(255)  NULL COMMENT '任务说明(展示在页面)',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_key (job_key, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '定时任务';

INSERT IGNORE INTO opsdeck_job
    (id, job_key, job_name, job_group, schedule_type, schedule_expr, enabled, description)
VALUES
    (1, 'server-probe',           '服务器探活',       'SERVER',   'INTERVAL', '30',             1, '主动探测服务器在线状态，连续 3 次失败判定失联/离线'),
    (2, 'host-meta-sync',         '主机信息同步',     'SERVER',   'CRON',     '0 15 3 * * ?',   1, '每日同步 SSH 服务器的操作系统、CPU 架构与核数'),
    (3, 'metric-collect',         '指标采集',         'METRIC',   'INTERVAL', '60',             1, '采集在线服务器的 CPU、内存、磁盘与网络指标'),
    (4, 'metric-aggregate',       '指标小时聚合',     'METRIC',   'CRON',     '0 5 * * * ?',    1, '每小时把上一小时原始指标聚合为小时粒度'),
    (5, 'metric-cleanup-raw',     '原始指标清理',     'METRIC',   'CRON',     '0 10 2 * * ?',   1, '按保留天数清理过期原始指标'),
    (6, 'metric-cleanup-hourly',  '聚合指标清理',     'METRIC',   'CRON',     '0 20 2 * * ?',   1, '按保留天数清理过期聚合指标'),
    (7, 'instance-status',        '实例状态巡检',     'INSTANCE', 'INTERVAL', '30',             1, '巡检运行中实例进程，发现被手工停止时标记异常退出'),
    (8, 'audit-cleanup',          '过期操作台账清理', 'AUDIT',    'CRON',     '0 30 2 * * ?',   1, '按保留天数清理过期操作台账');

DELETE FROM opsdeck_sys_config
WHERE config_key IN ('metric.collect.enabled', 'metric.collect.interval.sec', 'server.probe.interval.sec');
