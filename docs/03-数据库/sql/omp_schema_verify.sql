-- ----------------------------------------------------------------------------
-- OMP 建表结果核对脚本（只读，可在任意环境执行）
-- 用途：不使用 Flyway，各环境表结构靠人工保证一致（技术设计 T-09）。
--       上线或执行 upgrade/ 脚本后跑一遍，result 列应全部为 OK。
-- ----------------------------------------------------------------------------

-- 1. 表是否存在、注释与行数
SELECT table_name, table_comment, table_rows
FROM information_schema.tables
WHERE table_schema = 'omp'
ORDER BY table_name;

-- 2. 每张表的字段数是否与设计一致
SELECT e.table_name,
       e.column_count AS expected_columns,
       IFNULL(a.column_count, 0) AS actual_columns,
       IF(e.column_count = IFNULL(a.column_count, 0), 'OK', 'MISMATCH') AS result
FROM (
    SELECT 'omp_server'              AS table_name, 28 AS column_count
    UNION ALL SELECT 'omp_server_metric',         19
    UNION ALL SELECT 'omp_server_metric_hourly',  19
    UNION ALL SELECT 'omp_services',              11
    UNION ALL SELECT 'omp_service_version',       15
    UNION ALL SELECT 'omp_service_instance',      19
    UNION ALL SELECT 'omp_deploy_task',           15
    UNION ALL SELECT 'omp_deploy_item',           14
    UNION ALL SELECT 'omp_release_record',        11
    UNION ALL SELECT 'omp_sys_config',            10
) e
LEFT JOIN (
    SELECT table_name, COUNT(*) AS column_count
    FROM information_schema.columns
    WHERE table_schema = 'omp'
    GROUP BY table_name
) a ON a.table_name = e.table_name;

-- 3. 关键唯一索引是否齐全（逻辑删除依赖它们）
SELECT table_name, index_name, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS columns_in_index
FROM information_schema.statistics
WHERE table_schema = 'omp'
  AND non_unique = 0
  AND index_name <> 'PRIMARY'
GROUP BY table_name, index_name
ORDER BY table_name;

-- 4. 表字符集
SELECT table_name, table_collation
FROM information_schema.tables
WHERE table_schema = 'omp'
ORDER BY table_name;
