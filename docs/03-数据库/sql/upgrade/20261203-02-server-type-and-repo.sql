-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261203-02 服务器分角色 + 版本库存储位置
-- 目标版本：v1.1.1
--
-- 变更内容：
--   1. opsdeck_server 增加 server_type：APP 服务运行 / REPO 版本库，默认 APP
--      （NOT NULL DEFAULT 'APP'，存量行自动归为 APP，不需要 UPDATE）
--   2. opsdeck_server 增加 repo_root：版本库存放根目录，仅 REPO 类型有效
--   3. opsdeck_server 增加约束 ck_server_type、ck_repo_no_jdk
--   4. opsdeck_app_version 增加 storage_server_id：jar 所在服务器，NULL = 平台本机
--
-- 幂等：每步先查 information_schema，已存在则跳过（DO 0 为空操作）
-- 执行前请先备份：mysqldump opsdeck opsdeck_server opsdeck_app_version > backup.sql
-- 执行顺序：必须先于新版本代码上线（代码会读写这几个字段）
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- 1. opsdeck_server.server_type
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'server_type');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `server_type` VARCHAR(16) NOT NULL DEFAULT ''APP'' COMMENT ''服务器类型: APP服务运行/REPO版本库'' AFTER `host_ip`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. opsdeck_server.repo_root
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'repo_root');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `repo_root` VARCHAR(255) NULL COMMENT ''版本库存放根目录(绝对路径), 仅REPO类型有效'' AFTER `install_root`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. 约束 ck_server_type
SET @c := (SELECT COUNT(*) FROM information_schema.table_constraints
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_server_type');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD CONSTRAINT `ck_server_type` CHECK (`server_type` IN (''APP'', ''REPO''))',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4. 约束 ck_repo_no_jdk：REPO 类型不允许携带 JDK 与安装目录
--    反向约束（REPO 必须有 repo_root）不建，避免卡住「先建档、后补配置」的纳管流程，改由 Service 校验
SET @c := (SELECT COUNT(*) FROM information_schema.table_constraints
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_repo_no_jdk');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD CONSTRAINT `ck_repo_no_jdk` CHECK (`server_type` = ''APP'' OR (`jdk8_home` IS NULL AND `jdk11_home` IS NULL AND `jdk17_home` IS NULL AND `jdk21_home` IS NULL AND `default_jdk_major` IS NULL AND `install_root` IS NULL))',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 5. opsdeck_app_version.storage_server_id
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_app_version' AND column_name = 'storage_server_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_app_version` ADD COLUMN `storage_server_id` BIGINT NULL COMMENT ''jar所在服务器ID, NULL表示平台本机存储'' AFTER `file_path`',
    'DO 0');
PREPARE stmt FROM @s;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 6. 执行结果自检
SELECT 'opsdeck_server.server_type'        AS item, COUNT(*) AS present FROM information_schema.columns
 WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'server_type'
UNION ALL
SELECT 'opsdeck_server.repo_root',         COUNT(*) FROM information_schema.columns
 WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'repo_root'
UNION ALL
SELECT 'ck_server_type',               COUNT(*) FROM information_schema.table_constraints
 WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_server_type'
UNION ALL
SELECT 'ck_repo_no_jdk',               COUNT(*) FROM information_schema.table_constraints
 WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND constraint_name = 'ck_repo_no_jdk'
UNION ALL
SELECT 'opsdeck_app_version.storage_server_id', COUNT(*) FROM information_schema.columns
 WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_app_version' AND column_name = 'storage_server_id';
-- 期望：5 行 present 全为 1
