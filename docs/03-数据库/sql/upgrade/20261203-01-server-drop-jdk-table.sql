-- ----------------------------------------------------------------------------
-- OpsDeck 表结构变更 20261203-01
-- 主题：服务器 JDK 改为行内四列存储并删除 opsdeck_server_jdk 表；清理服务器表的容量与描述字段
-- 依据：docs/03-数据库/数据库表设计.md v1.1.0（变更记录 10.2）
-- 前置：已执行 opsdeck_schema.sql（v1.0.1）
-- 执行：mysql -uroot -p < 20261203-01-server-drop-jdk-table.sql
--
-- 变更清单
--   1. opsdeck_server 新增 jdk8_home / jdk11_home / jdk17_home / jdk21_home
--      存 JAVA_HOME（如 /opt/jdk-17.0.11），不是 .../bin/java
--   2. opsdeck_server 新增 default_jdk_major TINYINT（8/11/17/21），取代 default_jdk_id
--   3. opsdeck_server 删除 default_jdk_id / mem_total_mb / disk_total_mb / group_name / tags / remark
--   4. opsdeck_server 删除索引 idx_group_name
--   5. opsdeck_server.update_time 去掉 ON UPDATE CURRENT_TIMESTAMP，改由应用在业务更新时显式写入
--      （心跳每 15~30 秒刷新该列，ON UPDATE 会让"最后修改时间"失去含义）
--   6. opsdeck_server_metric 新增 mem_total_mb，作为内存使用率的分母
--   7. 删除 opsdeck_server_jdk 表（11 张表 → 10 张）
--
-- 数据迁移是有损的，执行前务必确认
--   - 每台服务器每个主版本只保留 1 个 JDK 路径，其余丢弃。四列结构本身装不下同版本多 JDK，
--     这是四列方案（而非 JSON 或独立表）的已知代价，见《数据库表设计》13 章。
--   - 保留规则：
--       a) 服务器默认 JDK（原 default_jdk_id 指向的记录）优先
--       b) 其次排除三类噪声：含 JavaAppletPlugin（浏览器插件）、等于 /usr/bin/java（符号链接）、
--          含 /jre/bin/java（同一 JDK 的 JRE 入口）
--       c) 剩余候选按 jdk_path 字典序取第一条
--   - 路径语义转换：原 jdk_path 存的是 .../bin/java 可执行文件，写入新列时剥掉 /bin/java 或
--     /jre/bin/java，得到 JAVA_HOME。渲染器 ScriptRenderer.javaHome() 对新旧两种写法都兼容，
--     但列名是 _home，内容必须是 JAVA_HOME，否则后续拼接 ${jdkX_home}/bin/java 会重复。
--   - 原默认 JDK 的主版本若不属 8/11/17/21，default_jdk_major 置 NULL，需人工重选。
--   - 本环境实测：8 条 JDK 记录迁为 4 条（192.168.5.24 的 JDK8×3 与 JDK21×3 各保留 1 条）。
--
-- 可重复执行：所有 DDL 先查 information_schema；数据迁移仅在 opsdeck_server_jdk 存在时执行，
--             源表删除后重跑会跳过迁移段，不会报错。
-- 生产执行前：mysqldump opsdeck_server opsdeck_server_jdk opsdeck_app_instance > backup_before_20261203.sql
-- ----------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- 1. opsdeck_server 新增 5 列
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'jdk8_home');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server ADD COLUMN jdk8_home VARCHAR(255) NULL COMMENT ''JDK8 的 JAVA_HOME, 留空表示该版本不可用'' AFTER cpu_cores',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'jdk11_home');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server ADD COLUMN jdk11_home VARCHAR(255) NULL COMMENT ''JDK11 的 JAVA_HOME, 留空表示该版本不可用'' AFTER jdk8_home',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'jdk17_home');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server ADD COLUMN jdk17_home VARCHAR(255) NULL COMMENT ''JDK17 的 JAVA_HOME, 留空表示该版本不可用'' AFTER jdk11_home',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'jdk21_home');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server ADD COLUMN jdk21_home VARCHAR(255) NULL COMMENT ''JDK21 的 JAVA_HOME, 留空表示该版本不可用'' AFTER jdk17_home',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'default_jdk_major');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server ADD COLUMN default_jdk_major TINYINT NULL COMMENT ''默认JDK主版本 8/11/17/21, 实例未指定时使用'' AFTER jdk21_home',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 取值约束：只允许四个受支持的主版本，防止写入 21.0.11 这类完整版本号或未来版本
SET @c := (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
           WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server'
             AND CONSTRAINT_NAME = 'ck_default_jdk_major');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server ADD CONSTRAINT ck_default_jdk_major CHECK (default_jdk_major IS NULL OR default_jdk_major IN (8, 11, 17, 21))',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 2. 数据迁移：默认 JDK 优先，精确落到对应版本列
-- ---------------------------------------------------------------------------

SET @has_jdk := (SELECT COUNT(*) FROM information_schema.TABLES
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server_jdk');

SET @sql := IF(@has_jdk = 1,
"UPDATE opsdeck_server s
   JOIN opsdeck_server_jdk j ON j.id = s.default_jdk_id AND j.deleted = 0
    SET s.default_jdk_major = IF(j.major_version IN (8, 11, 17, 21), j.major_version, NULL),
        s.jdk8_home  = IF(j.major_version = 8,  REPLACE(REPLACE(j.jdk_path, '/jre/bin/java', ''), '/bin/java', ''), s.jdk8_home),
        s.jdk11_home = IF(j.major_version = 11, REPLACE(REPLACE(j.jdk_path, '/jre/bin/java', ''), '/bin/java', ''), s.jdk11_home),
        s.jdk17_home = IF(j.major_version = 17, REPLACE(REPLACE(j.jdk_path, '/jre/bin/java', ''), '/bin/java', ''), s.jdk17_home),
        s.jdk21_home = IF(j.major_version = 21, REPLACE(REPLACE(j.jdk_path, '/jre/bin/java', ''), '/bin/java', ''), s.jdk21_home)
  WHERE s.deleted = 0",
'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 3. 数据迁移：未覆盖的版本从扫描结果兜底取一条（排除三类噪声）
-- ---------------------------------------------------------------------------

SET @sql := IF(@has_jdk = 1,
"UPDATE opsdeck_server s
   JOIN (SELECT server_id, MIN(jdk_path) AS p
           FROM opsdeck_server_jdk
          WHERE deleted = 0 AND major_version = 8
            AND jdk_path NOT LIKE '%JavaAppletPlugin%'
            AND jdk_path <> '/usr/bin/java'
            AND jdk_path NOT LIKE '%/jre/bin/java'
          GROUP BY server_id) t ON t.server_id = s.id
    SET s.jdk8_home = REPLACE(REPLACE(t.p, '/jre/bin/java', ''), '/bin/java', '')
  WHERE s.deleted = 0 AND s.jdk8_home IS NULL",
'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(@has_jdk = 1,
"UPDATE opsdeck_server s
   JOIN (SELECT server_id, MIN(jdk_path) AS p
           FROM opsdeck_server_jdk
          WHERE deleted = 0 AND major_version = 11
            AND jdk_path NOT LIKE '%JavaAppletPlugin%'
            AND jdk_path <> '/usr/bin/java'
            AND jdk_path NOT LIKE '%/jre/bin/java'
          GROUP BY server_id) t ON t.server_id = s.id
    SET s.jdk11_home = REPLACE(REPLACE(t.p, '/jre/bin/java', ''), '/bin/java', '')
  WHERE s.deleted = 0 AND s.jdk11_home IS NULL",
'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(@has_jdk = 1,
"UPDATE opsdeck_server s
   JOIN (SELECT server_id, MIN(jdk_path) AS p
           FROM opsdeck_server_jdk
          WHERE deleted = 0 AND major_version = 17
            AND jdk_path NOT LIKE '%JavaAppletPlugin%'
            AND jdk_path <> '/usr/bin/java'
            AND jdk_path NOT LIKE '%/jre/bin/java'
          GROUP BY server_id) t ON t.server_id = s.id
    SET s.jdk17_home = REPLACE(REPLACE(t.p, '/jre/bin/java', ''), '/bin/java', '')
  WHERE s.deleted = 0 AND s.jdk17_home IS NULL",
'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @sql := IF(@has_jdk = 1,
"UPDATE opsdeck_server s
   JOIN (SELECT server_id, MIN(jdk_path) AS p
           FROM opsdeck_server_jdk
          WHERE deleted = 0 AND major_version = 21
            AND jdk_path NOT LIKE '%JavaAppletPlugin%'
            AND jdk_path <> '/usr/bin/java'
            AND jdk_path NOT LIKE '%/jre/bin/java'
          GROUP BY server_id) t ON t.server_id = s.id
    SET s.jdk21_home = REPLACE(REPLACE(t.p, '/jre/bin/java', ''), '/bin/java', '')
  WHERE s.deleted = 0 AND s.jdk21_home IS NULL",
'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 4. 数据迁移：实例上固化的 JDK 路径统一成 JAVA_HOME 语义
--    存量实例存的是 .../bin/java，新逻辑写入的是 JAVA_HOME。渲染器对两者都兼容，
--    但保持同一列语义一致，避免后续按前缀匹配时出现两套写法。
-- ---------------------------------------------------------------------------

UPDATE opsdeck_app_instance
   SET jdk_path = REPLACE(REPLACE(jdk_path, '/jre/bin/java', ''), '/bin/java', '')
 WHERE deleted = 0
   AND jdk_path IS NOT NULL
   AND jdk_path LIKE '%/bin/java';

-- ---------------------------------------------------------------------------
-- 5. 删除 opsdeck_server 上迁移后无用的列
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'default_jdk_id');
SET @sql := IF(@c = 1, 'ALTER TABLE opsdeck_server DROP COLUMN default_jdk_id', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'mem_total_mb');
SET @sql := IF(@c = 1, 'ALTER TABLE opsdeck_server DROP COLUMN mem_total_mb', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'disk_total_mb');
SET @sql := IF(@c = 1, 'ALTER TABLE opsdeck_server DROP COLUMN disk_total_mb', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'group_name');
SET @sql := IF(@c = 1, 'ALTER TABLE opsdeck_server DROP COLUMN group_name', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'tags');
SET @sql := IF(@c = 1, 'ALTER TABLE opsdeck_server DROP COLUMN tags', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND COLUMN_NAME = 'remark');
SET @sql := IF(@c = 1, 'ALTER TABLE opsdeck_server DROP COLUMN remark', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 索引必须单独删：列删掉后索引不会自动消失
SET @c := (SELECT COUNT(*) FROM information_schema.STATISTICS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server' AND INDEX_NAME = 'idx_group_name');
SET @sql := IF(@c > 0, 'ALTER TABLE opsdeck_server DROP INDEX idx_group_name', 'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 6. update_time 去掉 ON UPDATE
--    心跳每 15~30 秒写一次该行，ON UPDATE 会持续刷新此列，使其等于"最后心跳时间"，
--    无法反映人工修改时间。改为由应用在业务更新时显式赋值。
-- ---------------------------------------------------------------------------

ALTER TABLE opsdeck_server
    MODIFY COLUMN update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
        COMMENT '更新时间(业务更新时由应用显式写入, 心跳不刷新)';

-- ---------------------------------------------------------------------------
-- 7. opsdeck_server_metric 新增内存总量，作为使用率的分母
--    指标行自带分母，历史回看时即使服务器扩过内存，也能还原当时的绝对值。
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'opsdeck_server_metric' AND COLUMN_NAME = 'mem_total_mb');
SET @sql := IF(@c = 0,
    'ALTER TABLE opsdeck_server_metric ADD COLUMN mem_total_mb BIGINT NULL COMMENT ''内存总量MB(采集时的分母)'' AFTER mem_usage',
    'DO 0');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 8. 删除 opsdeck_server_jdk 表（数据已迁入 opsdeck_server 的四个列）
-- ---------------------------------------------------------------------------

DROP TABLE IF EXISTS opsdeck_server_jdk;

-- ---------------------------------------------------------------------------
-- 执行后自检（人工确认，不改变结构）
--   SELECT id, server_name, jdk8_home, jdk11_home, jdk17_home, jdk21_home, default_jdk_major
--     FROM opsdeck_server WHERE deleted = 0;
--   -- 预期：jdkX_home 均为 JAVA_HOME（不以 /bin/java 结尾），default_jdk_major 属于 8/11/17/21
--   SELECT table_name, COUNT(*) AS cols FROM information_schema.COLUMNS
--    WHERE TABLE_SCHEMA = DATABASE() AND table_name IN ('opsdeck_server', 'opsdeck_server_metric')
--    GROUP BY table_name;
--   -- 预期：opsdeck_server 26 列，opsdeck_server_metric 16 列
--   SHOW TABLES LIKE 'opsdeck_server_jdk';
--   -- 预期：空
-- ----------------------------------------------------------------------------
