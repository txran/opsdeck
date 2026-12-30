-- ----------------------------------------------------------------------------
-- OpsDeck 建表结果核对脚本（只读，可在任意环境执行）
-- 用途：不使用 Flyway，各环境表结构靠人工保证一致（技术设计 T-09）。
--       上线或执行 upgrade/ 脚本后跑一遍，result 列应全部为 OK。
-- ----------------------------------------------------------------------------

-- 1. 表是否存在、注释与行数
SELECT table_name, table_comment, table_rows
FROM information_schema.tables
WHERE table_schema = 'opsdeck'
ORDER BY table_name;

-- 2. 每张表的字段数是否与设计一致
SELECT e.table_name,
       e.column_count AS expected_columns,
       IFNULL(a.column_count, 0) AS actual_columns,
       IF(e.column_count = IFNULL(a.column_count, 0), 'OK', 'MISMATCH') AS result
FROM (
    SELECT 'opsdeck_server'              AS table_name, 32 AS column_count
    UNION ALL SELECT 'opsdeck_server_metric',         19
    UNION ALL SELECT 'opsdeck_server_metric_hourly',  19
    UNION ALL SELECT 'opsdeck_department',             9
    UNION ALL SELECT 'opsdeck_environment',            9
    UNION ALL SELECT 'opsdeck_user',                  10
    UNION ALL SELECT 'opsdeck_role',                  10
    UNION ALL SELECT 'opsdeck_permission',            14
    UNION ALL SELECT 'opsdeck_user_role',              6
    UNION ALL SELECT 'opsdeck_user_scope',             7
    UNION ALL SELECT 'opsdeck_role_permission',        6
    UNION ALL SELECT 'opsdeck_audit_log',             21
    UNION ALL SELECT 'opsdeck_services',              12
    UNION ALL SELECT 'opsdeck_service_version',       17
    UNION ALL SELECT 'opsdeck_service_instance',      21
    UNION ALL SELECT 'opsdeck_deploy_task',           17
    UNION ALL SELECT 'opsdeck_deploy_item',           14
    UNION ALL SELECT 'opsdeck_release_record',        13
    UNION ALL SELECT 'opsdeck_sys_config',            10
    UNION ALL SELECT 'opsdeck_job',                   11
) e
LEFT JOIN (
    SELECT table_name, COUNT(*) AS column_count
    FROM information_schema.columns
    WHERE table_schema = 'opsdeck'
    GROUP BY table_name
) a ON a.table_name = e.table_name;

-- 3. 关键唯一索引是否齐全（逻辑删除依赖它们）
SELECT table_name, index_name, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS columns_in_index
FROM information_schema.statistics
WHERE table_schema = 'opsdeck'
  AND non_unique = 0
  AND index_name <> 'PRIMARY'
GROUP BY table_name, index_name
ORDER BY table_name;

-- 4. 表字符集
SELECT table_name, table_collation
FROM information_schema.tables
WHERE table_schema = 'opsdeck'
ORDER BY table_name;
