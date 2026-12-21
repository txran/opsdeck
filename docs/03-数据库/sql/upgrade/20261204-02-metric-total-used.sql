-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261204-02 指标表补充绝对值（总量 / 已用量）
-- 目标版本：v1.3.0
--
-- 变更内容：
--   opsdeck_server_metric           增加 mem_used_mb、disk_total_mb、disk_used_mb
--   opsdeck_server_metric_hourly    增加 mem_total_mb、mem_used_avg、mem_used_max、
--                                     disk_total_mb、disk_used_avg、disk_used_max
--
-- 背景：只存使用率无法回答「还剩多少」。20% 的内存在 8 GB 机器上是 1.6 GB，
--       在 128 GB 机器上是 25 GB，两者告警含义完全不同；磁盘同理，剩 5% 在 2 TB 盘上
--       还有 100 GB，在 50 GB 盘上只剩 2.5 GB。比率用于看趋势，绝对值用于判断是否要动手。
--
-- 为什么总量跟着每行存，而不是只查 opsdeck_server：
--   1. 扩容后总量变化，历史曲线的分母必须还原当时的值，否则旧数据会被新总量重新解释；
--   2. 查曲线只需扫一张表，不必回表 join；
--   3. 内存/磁盘总量本来就是每次采集都读到的东西，多存 8 字节换掉一次 join。
--
-- 为什么磁盘只存「使用率最高的那个挂载点」的总量与已用量：
--   与 disk_usage 的语义保持一致。各挂载点的完整明细已在 disk_detail（JSON）里，
--   每行都存一遍多挂载点的绝对值会把行宽撑大 3~5 倍，而曲线只需要一条主线。
--
-- CPU 为什么不加「总量 / 已用量」：核数是服务器属性（opsdeck_server.cpu_cores，纳管时快照），
--   CPU 没有「已用量」这个绝对值概念，只有时间占比。要看「用了几核」由 usage% × cores 算出，
--   不重复落库。
--
-- 幂等：逐列查 information_schema 后再 ADD COLUMN。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- opsdeck_server_metric（原始值）
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric' AND column_name = 'mem_used_mb');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric` ADD COLUMN `mem_used_mb` BIGINT NULL COMMENT ''内存已用MB'' AFTER `mem_total_mb`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric' AND column_name = 'disk_total_mb');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric` ADD COLUMN `disk_total_mb` BIGINT NULL COMMENT ''磁盘总量MB(使用率最高挂载点的总量)'' AFTER `disk_usage`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric' AND column_name = 'disk_used_mb');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric` ADD COLUMN `disk_used_mb` BIGINT NULL COMMENT ''磁盘已用MB(使用率最高挂载点的已用量)'' AFTER `disk_total_mb`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 修正 disk_detail 的注释，明确 JSON 内各挂载点同样带总量与已用量
ALTER TABLE `opsdeck_server_metric`
    MODIFY COLUMN `disk_detail` JSON NULL COMMENT '各挂载点明细[{mount,totalMb,usedMb,usage}]';

-- ---------------------------------------------------------------------------
-- opsdeck_server_metric_hourly（小时聚合）
--   总量取「该小时最后一个样本」，不做 avg：总量是阶跃值，跨扩容小时求平均会得到一个
--   不存在的容量（如 8G→16G 的小时算出 12G）。已用量存 avg/max，用于看峰值与均值。
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly' AND column_name = 'mem_total_mb');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric_hourly` ADD COLUMN `mem_total_mb` BIGINT NULL COMMENT ''内存总量MB(该小时最后样本)'' AFTER `mem_max`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly' AND column_name = 'mem_used_avg');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric_hourly` ADD COLUMN `mem_used_avg` DECIMAL(12,2) NULL COMMENT ''内存已用平均MB'' AFTER `mem_total_mb`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly' AND column_name = 'mem_used_max');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric_hourly` ADD COLUMN `mem_used_max` DECIMAL(12,2) NULL COMMENT ''内存已用峰值MB'' AFTER `mem_used_avg`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly' AND column_name = 'disk_total_mb');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric_hourly` ADD COLUMN `disk_total_mb` BIGINT NULL COMMENT ''磁盘总量MB(该小时最后样本)'' AFTER `disk_max`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly' AND column_name = 'disk_used_avg');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric_hourly` ADD COLUMN `disk_used_avg` DECIMAL(12,2) NULL COMMENT ''磁盘已用平均MB'' AFTER `disk_total_mb`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly' AND column_name = 'disk_used_max');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server_metric_hourly` ADD COLUMN `disk_used_max` DECIMAL(12,2) NULL COMMENT ''磁盘已用峰值MB'' AFTER `disk_used_avg`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 自检
SELECT 'metric new columns' AS item, COUNT(*) AS cnt
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric'
  AND column_name IN ('mem_used_mb', 'disk_total_mb', 'disk_used_mb')
UNION ALL
SELECT 'hourly new columns', COUNT(*)
FROM information_schema.columns
WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server_metric_hourly'
  AND column_name IN ('mem_total_mb', 'mem_used_avg', 'mem_used_max',
                      'disk_total_mb', 'disk_used_avg', 'disk_used_max');
-- 期望：3 / 6
