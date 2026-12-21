-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261204-03 服务模块统一命名 + 版本库支持同版本多次上传
-- 目标版本：v1.3.0
--
-- 变更内容：
--   1. 表改名：opsdeck_app → opsdeck_services
--              opsdeck_app_version → opsdeck_service_version   （中文名「服务版本库」）
--              opsdeck_app_instance → opsdeck_service_instance
--   2. 列改名：app_id → service_id（版本 / 实例 / 部署任务 / 发布记录）
--              app_code → service_code、app_name → service_name（服务主表）
--   3. 索引改名：uk_app_code / uk_app_version / idx_app_id / idx_app_status /
--                idx_app_time / idx_app_version 统一换成 service_ 前缀
--   4. opsdeck_services 删除 description、group_name、tags
--   5. opsdeck_service_version 增加 build_no，唯一键由 (service_id, version_no, deleted)
--      改为 (service_id, version_no, build_no, deleted)
--
-- 为什么加 build_no 而不是覆盖旧记录：
--   同一版本号重复上传有两种真实场景，且意图相反——
--     a) 修包：1.2.0 有 bug，重新打包仍是 1.2.0。此时要的是「换成新文件」；
--     b) 并存：给不同环境/客户各打一份 1.2.0。此时要的是「都留着，各自选」。
--   自动覆盖会让 (a) 丢掉旧文件、无法回滚，也会让 (b) 静默取错文件；
--   直接拒绝又会让 (a) 只能先删记录再传。加一列 build_no 把选择权交给用户：
--   每次上传自增，列表里显示为 1.2.0#1、1.2.0#2，部署时明确选哪一个。
--
-- 为什么连 app_name 一起改：
--   表都叫 opsdeck_services 了，留一个 app_name 会让后来的人以为还有另一张 app 表。
--   一次改干净，避免「半新半旧」的命名长期躺在代码里。
--
-- 幂等：每步先查 information_schema，重复执行不报错。
-- 执行顺序：先执行本脚本再上代码。旧代码读 opsdeck_app / app_id，改名后会立即报表不存在。
-- 备份：mysqldump opsdeck opsdeck_app opsdeck_app_version opsdeck_app_instance \
--                  opsdeck_deploy_task opsdeck_deploy_item opsdeck_release_record > backup_service.sql
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. 表改名
-- ---------------------------------------------------------------------------

SET @old := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_app');
SET @new := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services');
SET @s := IF(@old = 1 AND @new = 0, 'RENAME TABLE `opsdeck_app` TO `opsdeck_services`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_app_version');
SET @new := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version');
SET @s := IF(@old = 1 AND @new = 0, 'RENAME TABLE `opsdeck_app_version` TO `opsdeck_service_version`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_app_instance');
SET @new := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance');
SET @s := IF(@old = 1 AND @new = 0, 'RENAME TABLE `opsdeck_app_instance` TO `opsdeck_service_instance`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 2. 列改名 app_id → service_id（5 张表）
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'app_id');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_service_version` RENAME COLUMN `app_id` TO `service_id`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND column_name = 'app_id');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_service_instance` RENAME COLUMN `app_id` TO `service_id`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND column_name = 'app_id');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_deploy_task` RENAME COLUMN `app_id` TO `service_id`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_item' AND column_name = 'app_id');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_deploy_item` RENAME COLUMN `app_id` TO `service_id`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND column_name = 'app_id');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_release_record` RENAME COLUMN `app_id` TO `service_id`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- app_code → service_code、app_name → service_name
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'app_code');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_services` RENAME COLUMN `app_code` TO `service_code`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'app_name');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_services` RENAME COLUMN `app_name` TO `service_name`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 3. 索引改名（RENAME COLUMN 不会改索引名）
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND index_name = 'uk_app_code');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_services` RENAME INDEX `uk_app_code` TO `uk_service_code`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND index_name = 'idx_app_id');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_version` RENAME INDEX `idx_app_id` TO `idx_service_id`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND index_name = 'idx_app_status');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_instance` RENAME INDEX `idx_app_status` TO `idx_service_status`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND index_name = 'idx_app_time');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_deploy_task` RENAME INDEX `idx_app_time` TO `idx_service_time`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND index_name = 'idx_app_version');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_deploy_task` RENAME INDEX `idx_app_version` TO `idx_service_version`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND index_name = 'idx_app_time');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_release_record` RENAME INDEX `idx_app_time` TO `idx_service_time`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 4. opsdeck_services 删除 description / group_name / tags
--    这三个字段在 v1.1.0 已从 opsdeck_server 删掉，服务表同步删除：分组与标签的诉求
--    由服务编码前缀或外部 CMDB 承担，本平台不做二级分类。
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'description');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_services` DROP COLUMN `description`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'group_name');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_services` DROP COLUMN `group_name`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'tags');
SET @s := IF(@c = 1, 'ALTER TABLE `opsdeck_services` DROP COLUMN `tags`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 5. 服务版本库：增加 build_no，并重建唯一键
--    存量行全部为 1（DEFAULT 1 自动填），与原先「一个版本号只有一份」的历史一致。
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'build_no');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_service_version` ADD COLUMN `build_no` INT NOT NULL DEFAULT 1 COMMENT ''小版本号: 同一版本号的第N次上传, 从1自增'' AFTER `version_no`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 删旧唯一键（表改名后索引名仍是 uk_app_version）
SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND index_name = 'uk_app_version');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_version` DROP INDEX `uk_app_version`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 兜底：若上一轮已改名成 uk_service_version 但还没拆掉，也一并删
SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND index_name = 'uk_service_version');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_version` DROP INDEX `uk_service_version`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 新唯一键
SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND index_name = 'uk_service_version_no');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_service_version` ADD UNIQUE KEY `uk_service_version_no` (`service_id`, `version_no`, `build_no`, `deleted`)',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 6. 自检
-- ---------------------------------------------------------------------------
SELECT 'opsdeck_app left' AS item, COUNT(*) AS cnt
FROM information_schema.tables WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_app'
UNION ALL
SELECT 'service tables', COUNT(*)
FROM information_schema.tables
WHERE table_schema = 'opsdeck' AND table_name IN ('opsdeck_services', 'opsdeck_service_version', 'opsdeck_service_instance')
UNION ALL
SELECT 'app_id left', COUNT(*)
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND column_name = 'app_id'
  AND table_name IN ('opsdeck_service_version', 'opsdeck_service_instance', 'opsdeck_deploy_task', 'opsdeck_release_record')
UNION ALL
SELECT 'build_no', COUNT(*)
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'build_no'
UNION ALL
SELECT 'uk_service_version_no', COUNT(*)
FROM information_schema.statistics
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND index_name = 'uk_service_version_no';
-- 期望：0 / 3 / 0 / 1 / 4（唯一键 4 列各占一行）
