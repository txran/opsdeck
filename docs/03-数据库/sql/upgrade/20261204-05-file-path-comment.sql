-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261204-05 同步 opsdeck_service_version.file_path 列注释
-- 目标版本：v1.3.1
--
-- 变更内容：
--   仅修改 file_path 的 COMMENT，字段类型、长度、可空性、位置、索引均不变。
--   新注释体现 v1.3.1 的落盘规则：一个服务一个目录，版本平铺，
--   路径形如 order/order-1.2.0-2.jar。
--
-- 为什么要单独出一个脚本：
--   注释也是表元数据的一部分。直接改主脚本 opsdeck_schema.sql 只对新库生效，
--   已执行过 20261204-03 的库不会重跑主脚本，注释会停在旧文案上，
--   后来的人用 SHOW FULL COLUMNS 看到的就是错的路径规则。
--   按「不改已执行脚本」的规则，只能新增一个只改注释的幂等脚本。
--
-- 幂等：先查 information_schema.columns.column_comment，命中新文案就跳过。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

SET @need := (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = 'opsdeck'
      AND table_name = 'opsdeck_service_version'
      AND column_name = 'file_path'
      AND column_comment NOT LIKE '%order-1.2.0-2.jar%'
);

SET @sql := IF(@need = 1,
    'ALTER TABLE `opsdeck_service_version` MODIFY COLUMN `file_path` VARCHAR(500) NOT NULL COMMENT ''存储相对路径, 形如 order/order-1.2.0-2.jar(相对storage_server_id的存储根目录; 为空时相对平台本机.work/storage)''',
    'SELECT ''file_path 注释已是目标文案, 跳过'' AS msg'
);

PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 自检：期望输出含 order-1.2.0-2.jar 的注释、类型 varchar(500)、NO
SELECT column_name, column_type, is_nullable, column_comment
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'file_path';
