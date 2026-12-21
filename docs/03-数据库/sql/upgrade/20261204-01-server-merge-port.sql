-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261204-01 服务器端口合并：ssh_port + agent_port → access_port
-- 目标版本：v1.3.0
--
-- 变更内容：
--   1. opsdeck_server 增加 access_port    —— 一个服务器同时只有一种接入通道，端口二选一
--   2. 按 access_type 回填存量数据     —— AGENT 取 agent_port，其余取 ssh_port
--   3. 删除 ssh_port、agent_port
--   4. 增加 ck_access_port 约束
--
-- 背景：access_type 是单选枚举（SSH_PASSWORD / SSH_KEY / AGENT），一台机器在同一时刻
--       只走一条通道，用两个端口列意味着永远有一列是空的。合并后「端口」的语义变成
--       「当前接入通道的端口」，由 access_type 决定该端口的协议。
--
-- 代价（写入表设计「已知约束」）：切换接入通道时端口要重填一次，不能保留另一通道的旧值。
--       例如 SSH:22 的服务器改装 Agent 后改为 AGENT:9781，原来那个 22 不会留着；
--       若要回退到 SSH，需重新填 22。一期通道切换是低频人工操作，接受这个代价。
--
-- 幂等：加列、删列、加约束前均查 information_schema；回填只更新 access_port IS NULL 的行，
--       重复执行不会覆盖已修正的值。
-- 执行顺序：先执行本脚本再上代码。旧代码读 ssh_port / agent_port，删列后会启动失败。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- 1. 新增 access_port（先允许为空，回填后再收紧）
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'access_port');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `access_port` INT NULL COMMENT ''接入端口(随access_type: SSH默认22, Agent默认9781)'' AFTER `access_type`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. 回填：优先取当前通道对应的端口，其次取另一个，最后兜底 22
SET @has_ssh   := (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'ssh_port');
SET @has_agent := (SELECT COUNT(*) FROM information_schema.columns
                   WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'agent_port');

SET @s := IF(@has_ssh + @has_agent > 0,
    CONCAT(
      'UPDATE `opsdeck_server` SET `access_port` = CASE ',
        IF(@has_agent > 0, 'WHEN `access_type` = ''AGENT'' AND `agent_port` IS NOT NULL AND `agent_port` > 0 THEN `agent_port` ', ''),
        IF(@has_ssh   > 0, 'WHEN `ssh_port` IS NOT NULL AND `ssh_port` > 0 THEN `ssh_port` ', ''),
        IF(@has_agent > 0, 'WHEN `agent_port` IS NOT NULL AND `agent_port` > 0 THEN `agent_port` ', ''),
        'ELSE 22 END ',
      'WHERE `access_port` IS NULL'),
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. 收紧为 NOT NULL
UPDATE `opsdeck_server` SET `access_port` = 22 WHERE `access_port` IS NULL;
ALTER TABLE `opsdeck_server`
    MODIFY COLUMN `access_port` INT NOT NULL COMMENT '接入端口(随access_type: SSH默认22, Agent默认9781)';

-- 4. 删除旧的两列
SET @s := IF(@has_ssh > 0, 'ALTER TABLE `opsdeck_server` DROP COLUMN `ssh_port`', 'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @s := IF(@has_agent > 0, 'ALTER TABLE `opsdeck_server` DROP COLUMN `agent_port`', 'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 5. 端口范围约束
SET @c := (SELECT COUNT(*) FROM information_schema.table_constraints
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_access_port');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD CONSTRAINT `ck_access_port` CHECK (`access_port` BETWEEN 1 AND 65535)',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 6. 自检
SELECT 'opsdeck_server.access_port' AS item, COUNT(*) AS cnt
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'access_port'
UNION ALL
SELECT 'legacy port columns left', COUNT(*)
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name IN ('ssh_port', 'agent_port')
UNION ALL
SELECT 'ck_access_port', COUNT(*)
FROM information_schema.table_constraints
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_access_port'
UNION ALL
SELECT 'null access_port', COUNT(*) FROM `opsdeck_server` WHERE `access_port` IS NULL;
-- 期望：1 / 0 / 1 / 0
