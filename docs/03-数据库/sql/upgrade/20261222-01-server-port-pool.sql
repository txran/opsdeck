-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261222-01 服务器端口池与移除服务默认端口
-- 目标版本：v1.5.0
--
-- 变更内容：
--   1. opsdeck_server 增加 service_port_start / service_port_end（服务端口池）
--   2. 存量 APP 服务器回填默认端口池 20000-29999，REPO 清空端口池
--   3. 增加 ck_service_port_pool 约束
--   4. 删除 opsdeck_services.default_port（端口改由部署时按服务器端口池统一分配）
--
-- 幂等：加列、加约束、删列前均查 information_schema；回填只更新端口池为空的行。
-- 执行顺序：先备份并执行本脚本，再重启应用（MyBatis-Plus 会查询新增列）。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- 1. 新增端口池起止列（先允许为空，回填后再由 APP 校验保证非空）
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'service_port_start');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `service_port_start` INT NULL COMMENT ''服务端口池起始端口, 仅APP有效'' AFTER `install_root`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'service_port_end');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `service_port_end` INT NULL COMMENT ''服务端口池结束端口, 仅APP有效'' AFTER `service_port_start`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. 回填存量数据
UPDATE `opsdeck_server`
SET `service_port_start` = 20000, `service_port_end` = 29999
WHERE `server_type` = 'APP' AND `service_port_start` IS NULL AND `service_port_end` IS NULL;

UPDATE `opsdeck_server`
SET `service_port_start` = NULL, `service_port_end` = NULL
WHERE `server_type` = 'REPO';

-- 3. 端口池约束
SET @c := (SELECT COUNT(*) FROM information_schema.table_constraints
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server'
             AND constraint_name = 'ck_service_port_pool');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD CONSTRAINT `ck_service_port_pool` CHECK ('
    '(`server_type` = ''REPO'' AND `service_port_start` IS NULL AND `service_port_end` IS NULL) '
    'OR (`server_type` = ''APP'' AND `service_port_start` IS NOT NULL AND `service_port_end` IS NOT NULL '
    'AND `service_port_start` >= 1024 AND `service_port_end` <= 65535 '
    'AND `service_port_start` <= `service_port_end`))',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4. 删除服务默认端口
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'default_port');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_services` DROP COLUMN `default_port`', 'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 5. 自检
SELECT 'server.service_port_start' AS item, COUNT(*) AS cnt
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'service_port_start'
UNION ALL
SELECT 'server.service_port_end', COUNT(*)
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'service_port_end'
UNION ALL
SELECT 'ck_service_port_pool', COUNT(*)
FROM information_schema.table_constraints
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_service_port_pool'
UNION ALL
SELECT 'app null port pool', COUNT(*)
FROM `opsdeck_server`
WHERE `server_type` = 'APP' AND (`service_port_start` IS NULL OR `service_port_end` IS NULL)
UNION ALL
SELECT 'repo non-null port pool', COUNT(*)
FROM `opsdeck_server`
WHERE `server_type` = 'REPO' AND (`service_port_start` IS NOT NULL OR `service_port_end` IS NOT NULL)
UNION ALL
SELECT 'services.default_port left', COUNT(*)
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'default_port';
-- 期望：1 / 1 / 1 / 0 / 0 / 0
