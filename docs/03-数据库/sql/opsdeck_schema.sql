-- ----------------------------------------------------------------------------
-- OpsDeck 微服务运维管理平台 建库建表脚本
-- 版本：v1.5.0    日期：2026-12-23
-- 说明：本脚本反映当前完整结构（含二期权限管理），供全新建库使用。存量库请勿重跑本脚本
--       （全是 IF NOT EXISTS，不会改已存在的表），按序执行 upgrade/ 下的增量脚本。
-- 依据：docs/03-数据库/数据库表设计.md（表结构的唯一权威描述；本脚本是它的落地实现）
--       架构决策见 docs/02-设计/微服务运维管理平台-技术设计文档.md 第六章
--
-- 执行方式（手工一次性执行，平台启动时不会自动改表）：
--   mysql -uroot -p < opsdeck_schema.sql
-- 兼容：MySQL 8.0 与 9.x（未使用 9 才有的语法）
-- 约定：
--   1. 库表以 opsdeck_ 前缀，字段小写下划线，避开 MySQL 关键字（见各字段注释）
--   2. 主键为雪花 ID，由应用生成
--   3. 逻辑删除字段 deleted：0 未删除，删除时写入本行主键，
--      唯一索引统一建成 (业务字段, deleted)，同名已删除行互不冲突
--   4. 后续表结构变更写在同目录 upgrade/ 下，按日期命名，手工执行
-- ----------------------------------------------------------------------------

CREATE DATABASE IF NOT EXISTS `opsdeck`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE `opsdeck`;

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 服务器模块
-- ----------------------------------------------------------------------------

-- 服务器
CREATE TABLE IF NOT EXISTS opsdeck_server (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门',
    environment_id       BIGINT        NOT NULL COMMENT '归属环境(必须属于该部门子树)',
    server_name          VARCHAR(64)   NOT NULL COMMENT '服务器名称',
    host_ip              VARCHAR(64)   NOT NULL COMMENT 'IP或主机名',
    server_type          VARCHAR(16)   NOT NULL DEFAULT 'APP' COMMENT '服务器类型: APP服务运行/REPO版本库',
    access_type          VARCHAR(16)   NOT NULL COMMENT '接入方式: SSH_PASSWORD/SSH_KEY/AGENT',
    access_port          INT           NOT NULL COMMENT '接入端口(随access_type: SSH默认22, Agent默认9781)',
    ssh_user             VARCHAR(64)   NULL COMMENT 'SSH用户名(user为关键字)',
    auth_secret          TEXT          NULL COMMENT 'SSH密码或私钥(AES-GCM加密)',
    key_passphrase       TEXT          NULL COMMENT '私钥口令(加密)',
    agent_id             VARCHAR(64)   NULL COMMENT 'Agent唯一标识',
    agent_token          TEXT          NULL COMMENT 'Agent访问令牌(SM4加密, 平台调用Agent时携带, 必须可还原)',
    agent_version        VARCHAR(32)   NULL COMMENT 'Agent版本(healthz探测时带回)',
    online_status        VARCHAR(16)   NOT NULL DEFAULT 'OFFLINE' COMMENT 'ONLINE/OFFLINE/LOST',
    fail_count           INT           NOT NULL DEFAULT 0 COMMENT '连续连接失败次数(SSH或Agent探测)',
    last_heartbeat_time  DATETIME      NULL COMMENT '最后一次探测成功时间',
    os_name              VARCHAR(128)  NULL COMMENT '操作系统',
    cpu_arch             VARCHAR(16)   NULL COMMENT 'CPU架构 x86_64/aarch64',
    cpu_cores            INT           NULL COMMENT 'CPU核数(纳管时快照, 负载的参照系)',
    jdk8_home            VARCHAR(255)  NULL COMMENT 'JDK8的JAVA_HOME, 留空表示该版本不可用',
    jdk11_home           VARCHAR(255)  NULL COMMENT 'JDK11的JAVA_HOME',
    jdk17_home           VARCHAR(255)  NULL COMMENT 'JDK17的JAVA_HOME',
    jdk21_home           VARCHAR(255)  NULL COMMENT 'JDK21的JAVA_HOME',
    default_jdk_major    TINYINT       NULL COMMENT '默认JDK主版本 8/11/17/21, 实例未指定时使用',
    install_root         VARCHAR(255)  NULL COMMENT '实例安装目录(绝对路径), 为空时该服务器不可部署',
    service_port_start   INT           NULL COMMENT '服务端口池起始端口, 仅APP有效',
    service_port_end     INT           NULL COMMENT '服务端口池结束端口, 仅APP有效',
    repo_root            VARCHAR(255)  NULL COMMENT '版本库存放根目录(绝对路径), 仅REPO类型有效',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间(业务更新时由应用显式写入, 探活不刷新)',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_server_name (server_name, department_id, environment_id, deleted),
    UNIQUE KEY uk_agent_id (agent_id),
    KEY idx_dept_env (department_id, environment_id),
    CONSTRAINT ck_default_jdk_major CHECK (default_jdk_major IS NULL OR default_jdk_major IN (8, 11, 17, 21)),
    CONSTRAINT ck_server_type CHECK (server_type IN ('APP', 'REPO')),
    CONSTRAINT ck_access_port CHECK (access_port BETWEEN 1 AND 65535),
    CONSTRAINT ck_service_port_pool CHECK ((server_type = 'REPO' AND service_port_start IS NULL AND service_port_end IS NULL) OR (server_type = 'APP' AND service_port_start IS NOT NULL AND service_port_end IS NOT NULL AND service_port_start >= 1024 AND service_port_end <= 65535 AND service_port_start <= service_port_end)),
    CONSTRAINT ck_repo_no_jdk CHECK (server_type = 'APP' OR (jdk8_home IS NULL AND jdk11_home IS NULL AND jdk17_home IS NULL AND jdk21_home IS NULL AND default_jdk_major IS NULL AND install_root IS NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '服务器';

-- 服务器指标（原始值，保留 7 天）
CREATE TABLE IF NOT EXISTS opsdeck_server_metric (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    server_id            BIGINT        NOT NULL COMMENT '服务器ID',
    collect_time         DATETIME      NOT NULL COMMENT '采集时间',
    cpu_usage            DECIMAL(5,2)  NULL COMMENT 'CPU使用率%',
    mem_usage            DECIMAL(5,2)  NULL COMMENT '内存使用率%',
    mem_total_mb         BIGINT        NULL COMMENT '内存总量MB(采集时的分母)',
    mem_used_mb          BIGINT        NULL COMMENT '内存已用MB',
    disk_usage           DECIMAL(5,2)  NULL COMMENT '使用率最高的挂载点%',
    disk_total_mb        BIGINT        NULL COMMENT '磁盘总量MB(使用率最高挂载点的总量)',
    disk_used_mb         BIGINT        NULL COMMENT '磁盘已用MB(使用率最高挂载点的已用量)',
    disk_detail          JSON          NULL COMMENT '各挂载点明细[{mount,totalMb,usedMb,usage}]',
    load_1m              DECIMAL(8,2)  NULL COMMENT '1分钟负载(load为关键字)',
    load_5m              DECIMAL(8,2)  NULL COMMENT '5分钟负载',
    load_15m             DECIMAL(8,2)  NULL COMMENT '15分钟负载',
    net_in_kb            BIGINT        NULL COMMENT '入流量KB/s(可以项)',
    net_out_kb           BIGINT        NULL COMMENT '出流量KB/s(可以项)',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    KEY idx_server_time (server_id, collect_time),
    KEY idx_collect_time (collect_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '服务器指标原始值';

-- 服务器指标（小时聚合，保留 90 天）
CREATE TABLE IF NOT EXISTS opsdeck_server_metric_hourly (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    server_id            BIGINT        NOT NULL COMMENT '服务器ID',
    stat_hour            DATETIME      NOT NULL COMMENT '统计小时(整点)',
    cpu_avg              DECIMAL(5,2)  NULL COMMENT 'CPU平均%',
    cpu_max              DECIMAL(5,2)  NULL COMMENT 'CPU峰值%',
    mem_avg              DECIMAL(5,2)  NULL COMMENT '内存平均%',
    mem_max              DECIMAL(5,2)  NULL COMMENT '内存峰值%',
    mem_total_mb         BIGINT        NULL COMMENT '内存总量MB(该小时最后样本)',
    mem_used_avg         DECIMAL(12,2) NULL COMMENT '内存已用平均MB',
    mem_used_max         DECIMAL(12,2) NULL COMMENT '内存已用峰值MB',
    disk_avg             DECIMAL(5,2)  NULL COMMENT '磁盘平均%',
    disk_max             DECIMAL(5,2)  NULL COMMENT '磁盘峰值%',
    disk_total_mb        BIGINT        NULL COMMENT '磁盘总量MB(该小时最后样本)',
    disk_used_avg        DECIMAL(12,2) NULL COMMENT '磁盘已用平均MB',
    disk_used_max        DECIMAL(12,2) NULL COMMENT '磁盘已用峰值MB',
    sample_count         INT           NOT NULL DEFAULT 0 COMMENT '样本数',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_server_hour (server_id, stat_hour),
    KEY idx_stat_hour (stat_hour)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '服务器指标小时聚合';

-- 注：opsdeck_agent_task 已于 v1.2.0 删除。Agent 改为常驻 HTTP 服务、平台直接 POST /exec 调用，
--     指令不再落库，任务队列与五态状态机一并取消（技术设计 ADR-005、表设计 6.5）。

-- ----------------------------------------------------------------------------
-- 服务模块（PRD 中的「服务」，表名 opsdeck_services，类名仍用 App* 与代码分层的 Service 区分）
-- ----------------------------------------------------------------------------

-- 服务定义
CREATE TABLE IF NOT EXISTS opsdeck_services (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门',
    environment_id       BIGINT        NOT NULL COMMENT '归属环境(必须属于该部门子树)',
    service_code         VARCHAR(64)   NOT NULL COMMENT '服务编码, 创建后不可改',
    service_name         VARCHAR(128)  NOT NULL COMMENT '服务名称',
    start_cmd_template   TEXT          NULL COMMENT '启动命令模板',
    default_jvm_args     TEXT          NULL COMMENT '默认JVM参数',
    default_prog_args    TEXT          NULL COMMENT '默认程序参数',
    env_json             JSON          NULL COMMENT '默认环境变量',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_service_code (service_code, department_id, environment_id, deleted),
    KEY idx_dept_env (department_id, environment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '服务定义';

-- 服务版本库（同一版本号可多次上传，build_no 区分）
CREATE TABLE IF NOT EXISTS opsdeck_service_version (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门(冗余自服务)',
    environment_id       BIGINT        NOT NULL COMMENT '归属环境(冗余自服务)',
    service_id           BIGINT        NOT NULL COMMENT '服务ID',
    version_no           VARCHAR(64)   NOT NULL COMMENT '版本号(version为关键字)',
    build_no             INT           NOT NULL DEFAULT 1 COMMENT '小版本号: 同一版本号的第N次上传, 从1自增',
    file_name            VARCHAR(255)  NOT NULL COMMENT '原始文件名',
    file_path            VARCHAR(500)  NOT NULL COMMENT '存储相对路径, 形如 order/order-1.2.0-2.jar(相对storage_server_id的存储根目录; 为空时相对平台本机.work/storage)',
    storage_server_id    BIGINT        NULL COMMENT 'jar所在服务器ID, NULL表示平台本机存储',
    file_size            BIGINT        NOT NULL COMMENT '文件大小(字节)',
    file_md5             CHAR(32)      NOT NULL COMMENT '文件MD5',
    change_note          VARCHAR(1000) NULL COMMENT '变更说明',
    enabled              TINYINT       NOT NULL DEFAULT 1 COMMENT '1启用 0禁用',
    upload_time          DATETIME      NULL COMMENT '上传完成时间',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_service_version_no (service_id, version_no, build_no, deleted),
    KEY idx_service_id (service_id),
    KEY idx_dept_env (department_id, environment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '服务版本库';

-- 服务实例
CREATE TABLE IF NOT EXISTS opsdeck_service_instance (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门(冗余自服务器)',
    environment_id       BIGINT        NOT NULL COMMENT '归属环境(冗余自服务器)',
    service_id           BIGINT        NOT NULL COMMENT '服务ID',
    server_id            BIGINT        NOT NULL COMMENT '服务器ID',
    version_id           BIGINT        NULL COMMENT '当前版本ID',
    jdk_path             VARCHAR(255)  NULL COMMENT '使用的JDK路径',
    port                 INT           NOT NULL COMMENT '端口',
    pid                  INT           NULL COMMENT '进程号',
    inst_status          VARCHAR(20)   NOT NULL COMMENT 'DEPLOYING/STARTING/RUNNING/STOPPING/STOPPED/DEPLOY_FAILED/ABNORMAL_EXIT/UNKNOWN',
    start_cmd            TEXT          NULL COMMENT '实例的启动命令',
    jvm_args             TEXT          NULL COMMENT '实例的JVM参数',
    prog_args            TEXT          NULL COMMENT '实例的程序参数',
    env_json             JSON          NULL COMMENT '实例的环境变量',
    install_dir          VARCHAR(255)  NOT NULL COMMENT 'jar所在目录(部署时按服务器配置拼出并固定)',
    start_time           DATETIME      NULL COMMENT '本次启动时间',
    pid_mem_mb           INT           NULL COMMENT '进程占用内存MB',
    source_type          VARCHAR(16)   NOT NULL DEFAULT 'DEPLOY' COMMENT 'DEPLOY部署/ADOPT纳管',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_server_port (server_id, port, deleted),
    KEY idx_service_status (service_id, inst_status),
    KEY idx_version_id (version_id),
    KEY idx_dept_env (department_id, environment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '服务实例';

-- 部署任务
CREATE TABLE IF NOT EXISTS opsdeck_deploy_task (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门(创建时当前上下文快照)',
    environment_id       BIGINT        NOT NULL COMMENT '归属环境(创建时当前上下文快照)',
    task_no              VARCHAR(32)   NOT NULL COMMENT '任务编号',
    service_id           BIGINT        NOT NULL COMMENT '服务ID',
    version_id           BIGINT        NOT NULL COMMENT '目标版本ID',
    task_type            VARCHAR(16)   NOT NULL COMMENT 'DEPLOY部署/ROLLBACK回滚',
    task_status          VARCHAR(16)   NOT NULL COMMENT 'RUNNING/SUCCESS/PARTIAL_FAIL/FAIL/INTERRUPTED',
    operator_name        VARCHAR(64)   NULL COMMENT '操作人(预留, 二期登录后填充)',
    total_count          INT           NOT NULL DEFAULT 0 COMMENT '实例总数',
    success_count        INT           NOT NULL DEFAULT 0 COMMENT '成功数',
    fail_count           INT           NOT NULL DEFAULT 0 COMMENT '失败数',
    start_time           DATETIME      NULL COMMENT '开始时间',
    end_time             DATETIME      NULL COMMENT '结束时间',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_no (task_no),
    KEY idx_service_time (service_id, create_time),
    KEY idx_service_version (service_id, version_id, task_status),
    KEY idx_dept_env_time (department_id, environment_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '部署任务';

-- 部署任务项（每个实例一行）
CREATE TABLE IF NOT EXISTS opsdeck_deploy_item (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    task_id              BIGINT        NOT NULL COMMENT '任务ID',
    server_id            BIGINT        NOT NULL COMMENT '服务器ID',
    instance_id          BIGINT        NULL COMMENT '实例ID',
    port                 INT           NOT NULL COMMENT '端口',
    item_status          VARCHAR(16)   NOT NULL COMMENT 'PENDING/RUNNING/SUCCESS/FAIL',
    current_step         VARCHAR(32)   NULL COMMENT '当前步骤',
    step_log             LONGTEXT      NULL COMMENT '步骤日志: 每步一行, 追加写入',
    error_msg            TEXT          NULL COMMENT '失败原因',
    start_time           DATETIME      NULL COMMENT '开始时间',
    end_time             DATETIME      NULL COMMENT '结束时间',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    KEY idx_task (task_id),
    KEY idx_server_status (server_id, item_status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '部署任务项';

-- 发布记录
CREATE TABLE IF NOT EXISTS opsdeck_release_record (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID)',
    department_id        BIGINT        NOT NULL COMMENT '归属部门(操作时当前上下文快照)',
    environment_id       BIGINT        NOT NULL COMMENT '归属环境(操作时当前上下文快照)',
    service_id           BIGINT        NOT NULL COMMENT '服务ID',
    instance_id          BIGINT        NULL COMMENT '实例ID',
    version_id           BIGINT        NULL COMMENT '版本ID',
    action_type          VARCHAR(16)   NOT NULL COMMENT 'DEPLOY/ROLLBACK/ADOPT/START/STOP/RESTART',
    result               VARCHAR(16)   NOT NULL COMMENT 'SUCCESS/FAIL',
    fail_reason          VARCHAR(500)  NULL COMMENT '失败原因',
    operator_name        VARCHAR(64)   NULL COMMENT '操作人(预留)',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    KEY idx_service_time (service_id, create_time),
    KEY idx_instance_time (instance_id, create_time),
    KEY idx_dept_env_time (department_id, environment_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '发布记录';

-- ----------------------------------------------------------------------------
-- 系统配置（运行期可改的参数，改完即时生效，不需要重启）
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS opsdeck_sys_config (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID, 1~999预留给脚本预置项)',
    config_key           VARCHAR(64)   NOT NULL COMMENT '配置键(点分小写, 如 metric.collect.interval.sec)',
    config_value         VARCHAR(1000) NOT NULL COMMENT '配置值(统一按字符串存, 由value_type解释)',
    value_type           VARCHAR(16)   NOT NULL DEFAULT 'STRING' COMMENT '值类型: STRING/INT/BOOL/JSON',
    config_group         VARCHAR(32)   NOT NULL DEFAULT 'COMMON' COMMENT '分组: METRIC/SERVER/DEPLOY/COMMON',
    description          VARCHAR(255)  NULL COMMENT '配置说明(展示在设置页)',
    editable             TINYINT       NOT NULL DEFAULT 1 COMMENT '1页面可改 0只读(内置项)',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key (config_key, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '系统配置';

INSERT IGNORE INTO opsdeck_sys_config
    (id, config_key, config_value, value_type, config_group, description, editable)
VALUES
    (3, 'metric.raw.retain.days', '7',  'INT', 'METRIC', '原始指标保留天数, 允许 1~90', 1),
    (4, 'metric.agg.retain.days', '90', 'INT', 'METRIC', '聚合指标保留天数, 允许 7~3650', 1);

-- ----------------------------------------------------------------------------
-- 定时任务（启停与调度表达式；任务清单由代码 JobCatalog 定义）
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS opsdeck_job (
    id                   BIGINT        NOT NULL COMMENT '主键(雪花ID, 1~999预留给脚本预置项)',
    job_key              VARCHAR(64)   NOT NULL COMMENT '任务键(代码注册, 如 server-probe)',
    job_name             VARCHAR(64)   NOT NULL COMMENT '任务名称',
    job_group            VARCHAR(32)   NOT NULL COMMENT '分组: SERVER/METRIC/INSTANCE/AUDIT',
    schedule_type        VARCHAR(16)   NOT NULL COMMENT '调度类型: INTERVAL/CRON',
    schedule_expr        VARCHAR(64)   NOT NULL COMMENT '调度表达式: INTERVAL为秒数, CRON为6段表达式',
    enabled              TINYINT       NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    description          VARCHAR(255)  NULL COMMENT '任务说明(展示在页面)',
    create_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0未删除, 删除时写入本行主键',
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_key (job_key, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '定时任务';

INSERT IGNORE INTO opsdeck_job
    (id, job_key, job_name, job_group, schedule_type, schedule_expr, enabled, description)
VALUES
    (1, 'server-probe',           '服务器探活',       'SERVER',   'INTERVAL', '30',             1, '主动探测服务器在线状态，连续 3 次失败判定失联/离线'),
    (2, 'host-meta-sync',         '主机信息同步',     'SERVER',   'CRON',     '0 15 3 * * ?',   1, '每日同步 SSH 服务器的操作系统、CPU 架构与核数'),
    (3, 'metric-collect',         '指标采集',         'METRIC',   'INTERVAL', '60',             1, '采集在线服务器的 CPU、内存、磁盘与网络指标'),
    (4, 'metric-aggregate',       '指标小时聚合',     'METRIC',   'CRON',     '0 5 * * * ?',    1, '每小时把上一小时原始指标聚合为小时粒度'),
    (5, 'metric-cleanup-raw',     '原始指标清理',     'METRIC',   'CRON',     '0 10 2 * * ?',   1, '按保留天数清理过期原始指标'),
    (6, 'metric-cleanup-hourly',  '聚合指标清理',     'METRIC',   'CRON',     '0 20 2 * * ?',   1, '按保留天数清理过期聚合指标'),
    (7, 'instance-status',        '实例状态巡检',     'INSTANCE', 'INTERVAL', '30',             1, '巡检运行中实例进程，发现被手工停止时标记异常退出'),
    (8, 'audit-cleanup',          '过期操作台账清理', 'AUDIT',    'CRON',     '0 30 2 * * ?',   1, '按保留天数清理过期操作台账');

-- ----------------------------------------------------------------------------
-- 权限管理（二期，ADR-0001）
-- ----------------------------------------------------------------------------

-- 部门（树，顶级为总部）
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

-- 环境（归属部门，创建部门时自动生成 dev）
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

-- 用户（本地账号）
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

-- 角色（全局）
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

-- 权限（代码定义，启动同步）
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

-- 用户角色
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

-- 用户授权范围（部门, 环境）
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

-- 角色权限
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

-- 操作台账（追加型，90天物理清理；无 update_time / deleted）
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

-- 初始部门、环境、内置角色（admin 用户由应用启动时创建）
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
