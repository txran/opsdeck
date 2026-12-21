-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261203-03 Agent 改为平台直连（删除任务表）
-- 目标版本：v1.2.0
--
-- 变更内容：
--   1. DROP TABLE opsdeck_agent_task          —— Agent 不再长轮询领任务，指令走 HTTP 同步调用
--   2. opsdeck_server 增加 agent_port         —— Agent 监听端口，默认 9781
--   3. agent_token 由 SM3 摘要改为 SM4 密文 —— 平台要带它去调 Agent，摘要无法还原
--   4. 清空存量 sm3: 令牌                 —— 不可还原，旧 Agent 必须重新注册或重置令牌
--   5. 修正三列注释                       —— 心跳语义改为主动探测
--
-- 幂等：删表用 IF EXISTS；加列与改注释先查 information_schema；清理按前缀匹配，重复执行无副作用
-- 执行前请先备份：mysqldump opsdeck opsdeck_server opsdeck_agent_task > backup.sql
-- 执行顺序：先执行本脚本再上代码。新代码会直接调用 agent_port，旧代码会读已删的表。
-- 风险提示：DROP TABLE 不可逆。opsdeck_agent_task 是过程数据（任务队列），不是审计数据，
--           需要留痕的操作在 opsdeck_release_record 中已有记录，因此不做归档。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- 1. 删除 Agent 任务表
DROP TABLE IF EXISTS `opsdeck_agent_task`;

-- 2. opsdeck_server.agent_port
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'agent_port');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `agent_port` INT NULL COMMENT ''Agent监听端口(默认9781), 与ssh_port独立'' AFTER `agent_token`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. 修正注释：agent_token 现在必须可还原；三个状态投影列的判定依据由心跳改为探测
ALTER TABLE `opsdeck_server`
    MODIFY COLUMN `agent_token`         TEXT         NULL COMMENT 'Agent访问令牌(SM4加密, 平台调用Agent时携带, 必须可还原)',
    MODIFY COLUMN `agent_version`       VARCHAR(32)  NULL COMMENT 'Agent版本(healthz探测时带回)',
    MODIFY COLUMN `fail_count`          INT          NOT NULL DEFAULT 0 COMMENT '连续连接失败次数(SSH或Agent探测)',
    MODIFY COLUMN `last_heartbeat_time` DATETIME     NULL COMMENT '最后一次探测成功时间',
    MODIFY COLUMN `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间(业务更新时由应用显式写入, 探活不刷新)';

-- 4. 清空不可还原的历史令牌（sm3: 摘要）
--    只匹配 sm3: 前缀，不动 v2: 与其他值；这类记录重新注册后才能被平台调用
UPDATE `opsdeck_server`
SET `agent_token` = NULL,
    `agent_port`  = NULL
WHERE `agent_token` LIKE 'sm3:%';

-- 5. 执行结果自检
SELECT 'opsdeck_agent_task dropped' AS item,
       IF(COUNT(*) = 0, 1, 0) AS ok
FROM information_schema.tables
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_agent_task'
UNION ALL
SELECT 'opsdeck_server.agent_port',
       (SELECT COUNT(*) FROM information_schema.columns
         WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'agent_port')
UNION ALL
SELECT 'sm3 token remaining',
       IF((SELECT COUNT(*) FROM opsdeck_server WHERE agent_token LIKE 'sm3:%') = 0, 1, 0);
-- 期望：3 行 ok 全为 1
