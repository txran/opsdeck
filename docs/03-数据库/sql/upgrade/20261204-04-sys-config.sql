-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261204-04 新增 opsdeck_sys_config 系统配置表
-- 目标版本：v1.3.0
--
-- 变更内容：
--   1. 建表 opsdeck_sys_config
--   2. 预置 5 条配置（采集开关、采集间隔、原始值保留天、聚合值保留天、探活间隔）
--
-- 为什么单独建表而不是塞进 application.yml：
--   「采集频率与保留天数可自定义」是产品需求，改它的人是运维，不是发布代码的人。
--   放配置文件意味着改一个数字要重启整个平台，且多实例部署时每台机器的文件都要同步改，
--   漏改一台就会写出不同密度的曲线。落库后：改一次、全实例立即生效、有留痕。
--
-- 为什么是键值表而不是每个配置一列：
--   配置项会持续增加（部署超时、并发数、告警阈值……），一列一项意味着每加一个配置
--   就要改表 + 改实体 + 改前端表单。键值表加配置只是插一行。
--   代价是类型不安全、无法用外键约束取值，因此加 value_type 与 Service 侧的白名单校验。
--
-- 为什么不用 Redis 存：
--   配置必须持久且可审计（谁在什么时候把保留天数从 7 改成 3）。Redis 是缓存，
--   重启可能丢、也无从查历史。读取时由应用加载到内存并监听变更，不每次查库。
--
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `opsdeck_sys_config` (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID, 1~999预留给脚本预置项)',
    config_key           VARCHAR(64)   NOT NULL COMMENT '配置键(点分小写, 如 metric.collect.interval.sec)',
    config_value         VARCHAR(1000) NOT NULL COMMENT '配置值(统一按字符串存, 由value_type解释)',
    value_type           VARCHAR(16)   NOT NULL DEFAULT 'STRING' COMMENT '值类型: STRING/INT/BOOL/JSON',
    config_group         VARCHAR(32)   NOT NULL DEFAULT 'COMMON' COMMENT '分组: METRIC/SERVER/DEPLOY/COMMON',
    description          VARCHAR(255)  NULL COMMENT '配置说明(展示在设置页)',
    editable             TINYINT       NOT NULL DEFAULT 1 COMMENT '1页面可改 0只读(内置项)',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key (config_key, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '系统配置';

-- 预置项：与主脚本保持一致。改默认值只改这里，代码侧不写死数字。
INSERT IGNORE INTO `opsdeck_sys_config`
    (id, config_key, config_value, value_type, config_group, description, editable)
VALUES
    (1, 'metric.collect.enabled',      'true', 'BOOL', 'METRIC', '是否采集服务器指标(维护窗口可临时关闭)', 1),
    (2, 'metric.collect.interval.sec', '60',   'INT',  'METRIC', '指标采集间隔(秒), 允许 10~3600', 1),
    (3, 'metric.raw.retain.days',      '7',    'INT',  'METRIC', '原始指标保留天数, 允许 1~90', 1),
    (4, 'metric.agg.retain.days',      '90',   'INT',  'METRIC', '聚合指标保留天数, 允许 7~3650', 1),
    (5, 'server.probe.interval.sec',   '30',   'INT',  'SERVER', '服务器探活间隔(秒), 允许 10~600', 1);

-- 自检
SELECT 'opsdeck_sys_config exists' AS item, COUNT(*) AS cnt
FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_sys_config'
UNION ALL
SELECT 'preset rows', COUNT(*) FROM `opsdeck_sys_config` WHERE `id` BETWEEN 1 AND 5 AND `deleted` = 0;
-- 期望：1 / 5
