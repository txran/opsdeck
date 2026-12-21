-- ----------------------------------------------------------------------------
-- OpsDeck 增量脚本
-- 20261211-01 权限管理（二期）
-- 目标版本：v1.4.0
--
-- 变更内容：
--   1. 新增 9 张表：opsdeck_department、opsdeck_environment、opsdeck_user、opsdeck_role、
--      opsdeck_permission、opsdeck_user_role、opsdeck_user_scope、opsdeck_role_permission、opsdeck_audit_log
--   2. 六张业务主表增加 department_id、environment_id，存量回填总部(1)/dev(1)
--   3. uk_server_name 改为 (server_name, department_id, environment_id, deleted)
--   4. uk_service_code 改为 (service_code, department_id, environment_id, deleted)
--   5. 六张业务主表增加按上下文过滤的索引
--   6. 初始部门、环境、SUPER_ADMIN 角色；admin 用户由应用启动时创建
--
-- 依据：docs/03-数据库/数据库表设计.md v1.4.0
--       docs/01-需求/微服务运维管理平台二期PRD-权限管理.md
--       docs/adr/0001-department-owned-environment-and-single-scope.md
--
-- 执行前：mysqldump 备份 opsdeck 库；应用先停止。
-- 幂等：逐列/逐索引查 information_schema 后再执行。
-- ----------------------------------------------------------------------------

USE `opsdeck`;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. 新建权限管理表
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS opsdeck_department (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    parent_id            BIGINT        NULL COMMENT '父部门ID, 顶级为NULL',
    dept_code            VARCHAR(64)   NOT NULL COMMENT '部门编码, 创建后不可改',
    dept_name            VARCHAR(128)  NOT NULL COMMENT '部门名称',
    sort                 INT           NOT NULL DEFAULT 0 COMMENT '同级排序',
    status               VARCHAR(16)   NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dept_code (dept_code, deleted),
    UNIQUE KEY uk_dept_name (dept_name, deleted),
    KEY idx_parent (parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '部门';

CREATE TABLE IF NOT EXISTS opsdeck_environment (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门',
    env_code             VARCHAR(64)   NOT NULL COMMENT '环境编码, 部门内唯一',
    env_name             VARCHAR(128)  NOT NULL COMMENT '环境名称, 部门内唯一',
    sort                 INT           NOT NULL DEFAULT 0 COMMENT '排序',
    status               VARCHAR(16)   NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_env_dept_code (department_id, env_code, deleted),
    UNIQUE KEY uk_env_dept_name (department_id, env_name, deleted),
    KEY idx_department (department_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '环境';

CREATE TABLE IF NOT EXISTS opsdeck_user (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    username             VARCHAR(64)   NOT NULL COMMENT '登录名, 全局唯一',
    display_name         VARCHAR(128)  NOT NULL COMMENT '姓名/展示名',
    password_hash        VARCHAR(255)  NOT NULL COMMENT 'PBKDF2-HMAC-SM3摘要, 格式{pbkdf2-sm3}$迭代$盐$哈希',
    status               VARCHAR(16)   NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    must_change_password TINYINT       NOT NULL DEFAULT 0 COMMENT '1=下次登录强制改密',
    last_login_time      DATETIME      NULL COMMENT '最后登录成功时间',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    KEY idx_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户';

CREATE TABLE IF NOT EXISTS opsdeck_role (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    role_code            VARCHAR(64)   NOT NULL COMMENT '角色编码, 创建后不可改',
    role_name            VARCHAR(128)  NOT NULL COMMENT '角色名称',
    role_desc            VARCHAR(255)  NULL COMMENT '说明',
    built_in             TINYINT       NOT NULL DEFAULT 0 COMMENT '1=内置, 不可删除/改编码',
    sort                 INT           NOT NULL DEFAULT 0 COMMENT '排序',
    status               VARCHAR(16)   NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code (role_code, deleted),
    UNIQUE KEY uk_role_name (role_name, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '角色';

CREATE TABLE IF NOT EXISTS opsdeck_permission (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    parent_id            BIGINT        NULL COMMENT '父节点, 顶级为NULL',
    perm_code            VARCHAR(128)  NOT NULL COMMENT '权限码, 全局唯一',
    perm_name            VARCHAR(128)  NOT NULL COMMENT '显示名称',
    perm_type            VARCHAR(16)   NOT NULL COMMENT 'DIR目录/MENU菜单/BUTTON按钮',
    route_path           VARCHAR(255)  NULL COMMENT '菜单路由, 仅MENU',
    component            VARCHAR(255)  NULL COMMENT '前端组件标识, 仅MENU',
    icon                 VARCHAR(64)   NULL COMMENT '图标',
    sort                 INT           NOT NULL DEFAULT 0 COMMENT '同级排序',
    visible              TINYINT       NOT NULL DEFAULT 1 COMMENT '1显示 0隐藏',
    built_in             TINYINT       NOT NULL DEFAULT 1 COMMENT '1=代码定义, 页面不可增删',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_perm_code (perm_code, deleted),
    KEY idx_parent (parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '权限';

CREATE TABLE IF NOT EXISTS opsdeck_user_role (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    user_id              BIGINT        NOT NULL COMMENT '用户ID',
    role_id              BIGINT        NOT NULL COMMENT '角色ID',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (user_id, role_id, deleted),
    KEY idx_role (role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户角色';

CREATE TABLE IF NOT EXISTS opsdeck_user_scope (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    user_id              BIGINT        NOT NULL COMMENT '用户ID',
    department_id        BIGINT        NOT NULL COMMENT '部门ID',
    environment_id       BIGINT        NOT NULL COMMENT '环境ID, 必须属于该部门子树',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_scope (user_id, department_id, environment_id, deleted),
    KEY idx_user (user_id),
    KEY idx_dept_env (department_id, environment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户授权范围';

CREATE TABLE IF NOT EXISTS opsdeck_role_permission (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    role_id              BIGINT        NOT NULL COMMENT '角色ID',
    permission_id        BIGINT        NOT NULL COMMENT '权限ID',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role_id, permission_id, deleted),
    KEY idx_permission (permission_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '角色权限';

CREATE TABLE IF NOT EXISTS opsdeck_audit_log (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    trace_id             VARCHAR(64)   NOT NULL COMMENT '链路ID',
    user_id              BIGINT        NULL COMMENT '用户ID, 登录失败等可为空',
    username             VARCHAR(64)   NULL COMMENT '用户名快照',
    department_id        BIGINT        NULL COMMENT '当前部门ID快照',
    department_name      VARCHAR(128)  NULL COMMENT '当前部门名称快照',
    environment_id       BIGINT        NULL COMMENT '当前环境ID快照',
    environment_name     VARCHAR(128)  NULL COMMENT '当前环境名称快照',
    request_method       VARCHAR(16)   NOT NULL COMMENT 'HTTP方法',
    request_uri          VARCHAR(500)  NOT NULL COMMENT '请求路径(不含变量)',
    query_string         VARCHAR(2000) NULL COMMENT '查询串(脱敏)',
    request_body         MEDIUMTEXT    NULL COMMENT '请求体(脱敏, 截断4KB)',
    http_status          INT           NOT NULL COMMENT 'HTTP状态码',
    business_code        INT           NULL COMMENT '业务码',
    duration_ms          BIGINT        NOT NULL COMMENT '耗时毫秒',
    client_ip            VARCHAR(64)   NULL COMMENT '客户端IP',
    user_agent           VARCHAR(500)  NULL COMMENT 'UA(截断)',
    success              TINYINT       NOT NULL COMMENT '1成功 0失败',
    error_msg            VARCHAR(1000) NULL COMMENT '错误信息',
    request_time         DATETIME      NOT NULL COMMENT '请求开始时间',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
    PRIMARY KEY (id),
    KEY idx_user_time (user_id, request_time),
    KEY idx_dept_env_time (department_id, environment_id, request_time),
    KEY idx_time (request_time),
    KEY idx_uri (request_uri)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '操作台账';

-- ---------------------------------------------------------------------------
-- 2. 初始部门、环境、内置角色
-- ---------------------------------------------------------------------------

INSERT IGNORE INTO opsdeck_department
    (id, parent_id, dept_code, dept_name, sort, status)
VALUES
    (1, NULL, 'HQ', '总部', 0, 'ENABLED');

INSERT IGNORE INTO opsdeck_environment
    (id, department_id, env_code, env_name, sort, status)
VALUES
    (1, 1, 'dev', 'dev', 0, 'ENABLED');

INSERT IGNORE INTO opsdeck_role
    (id, role_code, role_name, role_desc, built_in, sort, status)
VALUES
    (1, 'SUPER_ADMIN', '超级管理员', '内置角色, 拥有全部权限', 1, 0, 'ENABLED');

-- ---------------------------------------------------------------------------
-- 3. 六张业务主表增加归属列（先 NULL，回填后改 NOT NULL）
-- ---------------------------------------------------------------------------

-- opsdeck_server
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'department_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `department_id` BIGINT NULL COMMENT ''归属部门'' AFTER `id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'environment_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_server` ADD COLUMN `environment_id` BIGINT NULL COMMENT ''归属环境'' AFTER `department_id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- opsdeck_services
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'department_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_services` ADD COLUMN `department_id` BIGINT NULL COMMENT ''归属部门'' AFTER `id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'environment_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_services` ADD COLUMN `environment_id` BIGINT NULL COMMENT ''归属环境'' AFTER `department_id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- opsdeck_service_version
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'department_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_service_version` ADD COLUMN `department_id` BIGINT NULL COMMENT ''归属部门(冗余自服务)'' AFTER `id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'environment_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_service_version` ADD COLUMN `environment_id` BIGINT NULL COMMENT ''归属环境(冗余自服务)'' AFTER `department_id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- opsdeck_service_instance
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND column_name = 'department_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_service_instance` ADD COLUMN `department_id` BIGINT NULL COMMENT ''归属部门(冗余自服务器)'' AFTER `id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND column_name = 'environment_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_service_instance` ADD COLUMN `environment_id` BIGINT NULL COMMENT ''归属环境(冗余自服务器)'' AFTER `department_id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- opsdeck_deploy_task
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND column_name = 'department_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_deploy_task` ADD COLUMN `department_id` BIGINT NULL COMMENT ''归属部门(创建时快照)'' AFTER `id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND column_name = 'environment_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_deploy_task` ADD COLUMN `environment_id` BIGINT NULL COMMENT ''归属环境(创建时快照)'' AFTER `department_id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- opsdeck_release_record
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND column_name = 'department_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_release_record` ADD COLUMN `department_id` BIGINT NULL COMMENT ''归属部门(操作时快照)'' AFTER `id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND column_name = 'environment_id');
SET @s := IF(@c = 0,
    'ALTER TABLE `opsdeck_release_record` ADD COLUMN `environment_id` BIGINT NULL COMMENT ''归属环境(操作时快照)'' AFTER `department_id`',
    'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 存量数据全部归到 总部(1) / dev(1)
UPDATE `opsdeck_server`            SET `department_id` = 1, `environment_id` = 1 WHERE `department_id` IS NULL OR `environment_id` IS NULL;
UPDATE `opsdeck_services`          SET `department_id` = 1, `environment_id` = 1 WHERE `department_id` IS NULL OR `environment_id` IS NULL;
UPDATE `opsdeck_service_version`   SET `department_id` = 1, `environment_id` = 1 WHERE `department_id` IS NULL OR `environment_id` IS NULL;
UPDATE `opsdeck_service_instance`  SET `department_id` = 1, `environment_id` = 1 WHERE `department_id` IS NULL OR `environment_id` IS NULL;
UPDATE `opsdeck_deploy_task`       SET `department_id` = 1, `environment_id` = 1 WHERE `department_id` IS NULL OR `environment_id` IS NULL;
UPDATE `opsdeck_release_record`    SET `department_id` = 1, `environment_id` = 1 WHERE `department_id` IS NULL OR `environment_id` IS NULL;

-- 改为 NOT NULL（逐列判断，已 NOT NULL 则跳过）
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'department_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_server` MODIFY COLUMN `department_id` BIGINT NOT NULL COMMENT ''归属部门''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND column_name = 'environment_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_server` MODIFY COLUMN `environment_id` BIGINT NOT NULL COMMENT ''归属环境''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'department_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_services` MODIFY COLUMN `department_id` BIGINT NOT NULL COMMENT ''归属部门''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND column_name = 'environment_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_services` MODIFY COLUMN `environment_id` BIGINT NOT NULL COMMENT ''归属环境''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'department_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_version` MODIFY COLUMN `department_id` BIGINT NOT NULL COMMENT ''归属部门(冗余自服务)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND column_name = 'environment_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_version` MODIFY COLUMN `environment_id` BIGINT NOT NULL COMMENT ''归属环境(冗余自服务)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND column_name = 'department_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_instance` MODIFY COLUMN `department_id` BIGINT NOT NULL COMMENT ''归属部门(冗余自服务器)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND column_name = 'environment_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_service_instance` MODIFY COLUMN `environment_id` BIGINT NOT NULL COMMENT ''归属环境(冗余自服务器)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND column_name = 'department_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_deploy_task` MODIFY COLUMN `department_id` BIGINT NOT NULL COMMENT ''归属部门(创建时快照)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND column_name = 'environment_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_deploy_task` MODIFY COLUMN `environment_id` BIGINT NOT NULL COMMENT ''归属环境(创建时快照)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND column_name = 'department_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_release_record` MODIFY COLUMN `department_id` BIGINT NOT NULL COMMENT ''归属部门(操作时快照)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @c := (SELECT COUNT(*) FROM information_schema.columns
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND column_name = 'environment_id' AND is_nullable = 'YES');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_release_record` MODIFY COLUMN `environment_id` BIGINT NOT NULL COMMENT ''归属环境(操作时快照)''', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 4. 唯一索引调整
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND index_name = 'uk_server_name');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_server` DROP INDEX `uk_server_name`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
ALTER TABLE `opsdeck_server`
    ADD UNIQUE KEY `uk_server_name` (`server_name`, `department_id`, `environment_id`, `deleted`);

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND index_name = 'uk_service_code');
SET @s := IF(@c > 0, 'ALTER TABLE `opsdeck_services` DROP INDEX `uk_service_code`', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;
ALTER TABLE `opsdeck_services`
    ADD UNIQUE KEY `uk_service_code` (`service_code`, `department_id`, `environment_id`, `deleted`);

-- ---------------------------------------------------------------------------
-- 5. 归属过滤索引
-- ---------------------------------------------------------------------------

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_server' AND index_name = 'idx_dept_env');
SET @s := IF(@c = 0, 'ALTER TABLE `opsdeck_server` ADD KEY `idx_dept_env` (`department_id`, `environment_id`)', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_services' AND index_name = 'idx_dept_env');
SET @s := IF(@c = 0, 'ALTER TABLE `opsdeck_services` ADD KEY `idx_dept_env` (`department_id`, `environment_id`)', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_version' AND index_name = 'idx_dept_env');
SET @s := IF(@c = 0, 'ALTER TABLE `opsdeck_service_version` ADD KEY `idx_dept_env` (`department_id`, `environment_id`)', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_service_instance' AND index_name = 'idx_dept_env');
SET @s := IF(@c = 0, 'ALTER TABLE `opsdeck_service_instance` ADD KEY `idx_dept_env` (`department_id`, `environment_id`)', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_deploy_task' AND index_name = 'idx_dept_env_time');
SET @s := IF(@c = 0, 'ALTER TABLE `opsdeck_deploy_task` ADD KEY `idx_dept_env_time` (`department_id`, `environment_id`, `create_time`)', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @c := (SELECT COUNT(*) FROM information_schema.statistics
           WHERE table_schema = 'opsdeck' AND table_name = 'opsdeck_release_record' AND index_name = 'idx_dept_env_time');
SET @s := IF(@c = 0, 'ALTER TABLE `opsdeck_release_record` ADD KEY `idx_dept_env_time` (`department_id`, `environment_id`, `create_time`)', 'DO 0');
PREPARE stmt FROM @s; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------------
-- 6. 校验建议（执行后手工跑）
-- ---------------------------------------------------------------------------
-- SELECT COUNT(*) FROM opsdeck_server WHERE department_id IS NULL OR environment_id IS NULL;
-- SELECT COUNT(*) FROM opsdeck_services WHERE department_id IS NULL OR environment_id IS NULL;
-- SELECT COUNT(*) FROM opsdeck_service_version WHERE department_id IS NULL OR environment_id IS NULL;
-- SELECT COUNT(*) FROM opsdeck_service_instance WHERE department_id IS NULL OR environment_id IS NULL;
-- SELECT COUNT(*) FROM opsdeck_deploy_task WHERE department_id IS NULL OR environment_id IS NULL;
-- SELECT COUNT(*) FROM opsdeck_release_record WHERE department_id IS NULL OR environment_id IS NULL;