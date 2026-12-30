# 定时任务独立模块与启停/频率配置 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把后端 8 个 `@Scheduled` 定时任务收拢到独立模块 `opsdeck-module-job`，以 `opsdeck_job` 表驱动动态调度，并在系统管理界面提供启停与频率配置。

**Architecture:** 新增 Maven 模块 `opsdeck-module-job`（`web → job → app/server/system`，最终仍只打一个 `opsdeck-web.jar`），任务调度定义、动态排程、配置校验、分布式锁统一放在该模块；各业务模块只保留可被调用的执行逻辑，去掉 `@Scheduled`。配置存 `opsdeck_job`，写入实例立即重排，所有实例每 15 秒轮询重载；多实例互斥沿用 `ScheduledTaskLock`。前端新增系统管理菜单「定时任务」。

**Tech Stack:** Spring Boot 3.5 / Java 21 / MyBatis-Plus / MySQL 8 / Redis / Vue 3 + Element Plus + Vitest。

**Spec:** 本次会话确认的设计（决策摘要见本文件「Global Constraints」与 Tasks）；术语见 `CONTEXT.md` 的「定时任务 (Scheduled Job)」。

## Global Constraints

- 依赖单向：`opsdeck-web → opsdeck-module-job → opsdeck-module-app / opsdeck-module-server / opsdeck-module-system → opsdeck-common`；不可反向依赖。
- 业务模块只到 Service 层，Controller 放 `opsdeck-web`，不直接调 Mapper。
- 接口规则：`/api/system/job/{动作}`，路径不含 `{id}`，参数走 body；读 `GET`，写 `POST`；统一 `Result`；业务错误 `BizException`；`Long` ID 序列化为字符串。
- 枚举存字符串（`@EnumValue` 存枚举名，`@JsonValue` 输出同名）；前端状态映射集中在 `src/constants/status.js`。
- 定时任务清单由代码定义，表只存可改字段与状态；不提供新增/删除任务。
- 多实例互斥用 `ScheduledTaskLock`，job 层统一加锁，任务执行体不再各自加锁。
- 写入实例立即刷新重排；所有实例每 15 秒轮询 `opsdeck_job`，有变化才重排。
- 停用只阻止后续触发，不中断正在执行的一轮；重新启用或改频后重新计算下次触发点（INTERVAL 从生效时刻起算）。
- 8 个任务与默认值/范围固定：见 Task 2/3 的表；CRON 使用 Spring 6 段表达式且相邻触发间隔 ≥ 60 秒。
- `opsdeck_sys_config` 删除 `metric.collect.enabled`、`metric.collect.interval.sec`、`server.probe.interval.sec`；只保留 `metric.raw.retain.days`、`metric.agg.retain.days`。不考虑旧数据迁移兼容。
- 所有提交信息中文，格式 `feat: ...` / `fix: ...` / `refactor: ...`，正文说明改了什么与为什么，结尾带 `Co-Authored-By: Claude Code <noreply@anthropic.com>`。
- 改动完成前验证：`mvn test`；`npm run lint && npm test && npm run build`。测试后不留下后台进程。
- 新页面遵循 `docs/02-设计/前端开发规范.md`，不写死颜色/圆角/间距/字体字面量，不加 `.page` padding。

## Review Focus

- 其他实例改配置后 15 秒内生效：轮询比对 `enabled`/`schedule_expr`，仅变化任务重排，未变化任务不取消重排。
- 停用正在执行的任务不打断当前轮：取消 `ScheduledFuture` 用 `cancel(false)`；重新启用后按新规则计算下一次。
- 数据库中的 `schedule_expr` 被手工改坏时：启动不崩溃，回退到该任务默认表达式并打 error 日志（与 `SysConfigService` 的坏值兜底一致）。
- 同一任务上一轮未结束时下一触发点到来：本机 `AtomicBoolean` 跳过本轮，不重复执行、不互抢锁。
- 前端停用 `server-probe` / `instance-status` 必须二次确认；取消确认不调用接口、开关不变。
- 非超级管理员访问 `/api/system/job/**` 返回 403，普通用户看不到「定时任务」菜单。
- CRON 表达式误配成每秒执行（如 `* * * * * ?`）被后端拒绝并提示最小间隔 60 秒。

---

### Task 1: 文档更新（PRD / AGENTS / 技术设计）

**Files:**
- Modify: `AGENTS.md`
- Modify: `docs/01-需求/微服务运维管理平台一期PRD.md`
- Modify: `docs/01-需求/微服务运维管理平台二期PRD-权限管理.md`
- Modify: `docs/02-设计/微服务运维管理平台-技术设计文档.md`
- Modify: `opsdeck-backend/README.md`（若其列出模块依赖）

**Interfaces:**
- Consumes: 无
- Produces: 后续任务遵循的文档约定与接口/页面清单

- [ ] **Step 1: 更新 AGENTS.md 模块依赖约束**

把「后端硬约束」里的依赖链改为 `opsdeck-web → opsdeck-module-job → opsdeck-module-app → opsdeck-module-server → opsdeck-module-system → opsdeck-common`，并补充一句：定时任务统一在 `opsdeck-module-job`，业务模块不写 `@Scheduled`。

- [ ] **Step 2: 更新一期 PRD**

在 `docs/01-需求/微服务运维管理平台一期PRD.md`：
- 文档信息表新增版本行 `v1.8 | 2026-12-30 | 新增 FR-18 定时任务管理：...`。
- 修改 FR-05 中「采集频率与保留期可自定义」：采集开关与采集间隔改在「系统管理/定时任务」页配置；保留天数仍在「系统配置」页。
- 新增 `FR-18 定时任务管理（系统管理）`：列出 8 个系统定时任务；支持启停与频率配置（固定间隔秒数或 6 段 CRON，CRON 相邻触发 ≥ 60 秒）；变更即时生效不重启；停用探活/实例巡检二次确认；仅超级管理员可操作；不提供新增/删除任务；展示下次执行时间。
- 页面清单与 RTM 表补 FR-18 对应行。

- [ ] **Step 3: 更新二期 PRD**

在 `docs/01-需求/微服务运维管理平台二期PRD-权限管理.md` 的页面清单表新增一行：`| 系统管理/定时任务 | /system/jobs | 定时任务列表 | 启停、修改频率、预览 CRON 下次执行时间 |`，并注明菜单权限码 `menu:system:job`（权限目录启动同步，仅超级管理员默认可见）。

- [ ] **Step 4: 更新技术设计文档**

在 `docs/02-设计/微服务运维管理平台-技术设计文档.md`：
- 文档信息版本行补 `v0.17 | 2026-12-30 | 定时任务独立模块 opsdeck-module-job + opsdeck_job 表驱动启停/频率配置`。
- ADR 章节新增 `ADR-019：定时任务独立模块与数据库驱动动态调度`：静态 `@Scheduled` 无法在界面启停/改频；任务定义与调度集中在 `opsdeck-module-job`；`opsdeck_job` 存启停与调度表达式；写入实例立即重排 + 全实例 15 秒轮询；Redis 锁保证多实例同一轮只执行一次。ADR-016 注明调度参数已迁出，`opsdeck_sys_config` 仅保留保留天数等标量参数。
- 5.1 目录结构与 5.2 包结构补 `opsdeck-module-job` 及依赖链。
- 6.3 表清单补 `opsdeck_job`。
- 7.6、7.7 去掉硬编码 `@Scheduled` 周期描述，改为引用对应定时任务配置。
- 8.5 接口清单新增：`GET /api/system/job/list`、`POST /api/system/job/setEnabled`、`POST /api/system/job/updateSchedule`、`POST /api/system/job/preview`；说明系统配置仅剩 2 个保留天数键。
- 9.3 路由表补 `/system/jobs` → `menu:system:job`。
- 11.1 调度线程池说明改为 `opsdeck-module-job` 的 `jobTaskScheduler`（3 线程，前缀 `opsdeck-job-`）；11.2 周期表补说明默认周期来自 `opsdeck_job`。
- 15 章新增 `15.12 定时任务模块化（2026-12-30）` 记录实现与偏差；16.9 权限初始化说明 `menu:system:job` 由 `PermissionCatalog` 启动同步。

- [ ] **Step 5: 更新后端 README 模块列表（如存在）**

检查 `opsdeck-backend/README.md`，把 `opsdeck-module-job` 加入模块说明与依赖关系。

- [ ] **Step 6: Commit**

```bash
git add AGENTS.md docs/01-需求 docs/02-设计 opsdeck-backend/README.md
git commit -m "docs: 补充定时任务模块与启停频率配置设计" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 2: 数据库表设计与脚本

**Files:**
- Modify: `docs/03-数据库/数据库表设计.md`
- Modify: `docs/03-数据库/sql/opsdeck_schema.sql`
- Modify: `docs/03-数据库/sql/opsdeck_schema_verify.sql`
- Create: `docs/03-数据库/sql/upgrade/20261230-01-scheduled-job.sql`

**Interfaces:**
- Consumes: 无
- Produces: 表 `opsdeck_job`（11 列）与 8 行预置数据；`opsdeck_sys_config` 只剩 2 行。

- [ ] **Step 1: 更新表设计文档**

在 `docs/03-数据库/数据库表设计.md`：
- 文档信息：版本 `v1.6.0`、日期 `2026-12-30`、表数量 `20 张（一期 10 张 + 权限管理 9 张 + 定时任务 1 张）`。
- 第二章之后/表格清单（第 17 张附近）新增 `opsdeck_job` 行。
- 新增 `### 6.20 opsdeck_job 定时任务`：字段与索引按下方 Step 2 的 DDL；设计要点：清单由代码注册、表存可改项；启动缺少预置行直接失败；`schedule_expr` 被手工改坏时回退默认值并打 error 日志；范围校验在代码不落库；与 `opsdeck_sys_config` 的分工。
- 6.12 `opsdeck_sys_config`：预置项表只保留 `metric.raw.retain.days`、`metric.agg.retain.days` 两行，删除其余三行；说明调度开关/间隔/探活间隔已迁到 `opsdeck_job`。
- 末尾实体映射表补 `opsdeck_job | com.tang.wcg.opsdeck.job.ScheduledJob | opsdeck-module-job`；版本历史表新增 v1.6.0 行。

- [ ] **Step 2: 更新主建表脚本**

在 `docs/03-数据库/sql/opsdeck_schema.sql` 的 `opsdeck_sys_config` 之后新增：

```sql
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
```

并把 `opsdeck_sys_config` 预置 INSERT 改为只保留 id 3、4 两行：

```sql
INSERT IGNORE INTO opsdeck_sys_config
    (id, config_key, config_value, value_type, config_group, description, editable)
VALUES
    (3, 'metric.raw.retain.days', '7',  'INT', 'METRIC', '原始指标保留天数, 允许 1~90', 1),
    (4, 'metric.agg.retain.days', '90', 'INT', 'METRIC', '聚合指标保留天数, 允许 7~3650', 1);
```

- [ ] **Step 3: 新增升级脚本**

创建 `docs/03-数据库/sql/upgrade/20261230-01-scheduled-job.sql`：内容为 Step 2 的建表 + INSERT IGNORE + 删除旧键：

```sql
DELETE FROM opsdeck_sys_config
WHERE config_key IN ('metric.collect.enabled', 'metric.collect.interval.sec', 'server.probe.interval.sec');
```

脚本顶部注释说明：不考虑旧值迁移，调度默认值以本脚本预置行为准。

- [ ] **Step 4: 更新结构校验脚本**

`docs/03-数据库/sql/opsdeck_schema_verify.sql` 字段数期望表新增 `UNION ALL SELECT 'opsdeck_job', 11`。

- [ ] **Step 5: Commit**

```bash
git add docs/03-数据库
git commit -m "feat: 新增 opsdeck_job 表并移除系统配置中的调度项" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 3: 新增 Maven 模块 `opsdeck-module-job` 骨架

**Files:**
- Modify: `opsdeck-backend/pom.xml`
- Create: `opsdeck-backend/opsdeck-module-job/pom.xml`
- Modify: `opsdeck-backend/opsdeck-web/pom.xml`
- Modify: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/OpsdeckApplication.java`（注释依赖链）

**Interfaces:**
- Consumes: `opsdeck-module-app` / `opsdeck-module-server` / `opsdeck-module-system` / `opsdeck-common`
- Produces: 编译期模块 `com.tang.wcg.opsdeck.job`；后续 Job 类放在此模块

- [ ] **Step 1: 父 pom 注册模块与版本管理**

`opsdeck-backend/pom.xml`：
- `<modules>` 在 `opsdeck-module-app` 之后、`opsdeck-web` 之前加入 `<module>opsdeck-module-job</module>`。
- `<dependencyManagement>` 增加 `opsdeck-module-job`（`${project.version}`）。
- 更新顶部注释依赖方向为 `opsdeck-web → opsdeck-module-job → opsdeck-module-app → opsdeck-module-server → opsdeck-module-system → opsdeck-common`。

- [ ] **Step 2: 创建 `opsdeck-module-job/pom.xml`**

```xml
<project ...>
  <parent>...opsdeck-backend...1.0.0-SNAPSHOT</parent>
  <artifactId>opsdeck-module-job</artifactId>
  <description>定时任务模块：任务定义、调度引擎、配置管理与执行锁。只到 Service 层，不提供 Controller</description>
  <dependencies>
    <dependency><groupId>com.tang.wcg</groupId><artifactId>opsdeck-module-app</artifactId></dependency>
    <dependency><groupId>com.tang.wcg</groupId><artifactId>opsdeck-module-server</artifactId></dependency>
    <dependency><groupId>com.tang.wcg</groupId><artifactId>opsdeck-module-system</artifactId></dependency>
  </dependencies>
</project>
```

- [ ] **Step 3: `opsdeck-web` 依赖新模块**

`opsdeck-web/pom.xml` 增加 `opsdeck-module-job` 依赖；更新 `OpsdeckApplication` 注释中的依赖链。

- [ ] **Step 4: 验证编译**

Run: `cd opsdeck-backend && mvn -q -DskipTests compile`
Expected: BUILD SUCCESS。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/pom.xml opsdeck-backend/opsdeck-module-job opsdeck-backend/opsdeck-web/pom.xml opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/OpsdeckApplication.java
git commit -m "feat: 新增 opsdeck-module-job 模块骨架" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 4: 领域模块拆分定时任务并移除调度配置项

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/agent/AgentHealthProbe.java`
- Rename: `HostMetaSyncScheduler.java` → `HostMetaSyncService.java`（同目录）
- Rename: `ServerCollectScheduler.java` → `ServerCollectService.java`（`server/metric`）
- Rename: `InstanceStatusScheduler.java` → `InstanceStatusInspector.java`（`application/instance`）
- Modify: `opsdeck-backend/opsdeck-module-system/src/main/java/com/tang/wcg/opsdeck/system/audit/AuditLogService.java`
- Modify: `SysConfigKeys.java` / `SysConfigRules.java` / `SysConfigService.java`（`server/../system/config`）
- Modify: `opsdeck-common/src/main/java/com/tang/wcg/opsdeck/common/config/ExecutorConfig.java`
- Modify: `opsdeck-web/src/main/resources/application.yml`
- Test: `opsdeck-web/src/test/.../AgentHealthProbeTest.java`、`HostMetaSyncServiceTest.java`、`SysConfigServiceTest.java`、`SysConfigRulesTest.java`

**Interfaces:**
- Produces（Task 6 handlers 调用）：
  - `AgentHealthProbe.runRound(): void`
  - `HostMetaSyncService.runRound(): void`
  - `ServerCollectService.collectRound(): void`
  - `InstanceStatusInspector.runRound(): void`
  - `AuditLogService.cleanupExpired(): void`
  - `MetricService.aggregateHour(LocalDateTime) / cleanupRaw() / cleanupHourly()` 保持现有签名
- 构造器变化：
  - `AgentHealthProbe(ServerMapper, RemoteChannelFactory, AgentHttpClient, @Qualifier(REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor)`
  - `HostMetaSyncService(ServerMapper, RemoteChannelFactory, @Qualifier(REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor)`
  - `ServerCollectService(ServerMapper, RemoteChannelFactory, MetricService, @Qualifier(REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor)`
  - `InstanceStatusInspector(AppInstanceMapper, ServerMapper, RemoteChannelFactory, InstanceService, @Qualifier(REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor)`
  - `AuditLogService(AuditLogMapper, DataScopeService)`（去除 `ScheduledTaskLock`）

- [ ] **Step 1: 更新受影响测试（先写失败/改签名的测试）**

- `AgentHealthProbeTest`：构造 `new AgentHealthProbe(serverMapper, null, null, null)`；保留 `markSuccess` 与 `statusAfterFailure` 断言。
- `HostMetaSyncSchedulerTest` 重命名为 `HostMetaSyncServiceTest`：构造 `new HostMetaSyncService(mapper, factory, mock(ThreadPoolTaskExecutor.class))`；保留两个 `syncOne` 断言。
- `SysConfigServiceTest`：`reloadFailsWhenRequiredKeyIsMissing` 只保留 `metric.raw.retain.days` 一项（缺 `metric.agg.retain.days` 时抛 `IllegalStateException`）；`getIntFallsBackToDefaultOnBadValue` 用 `METRIC_RAW_RETAIN_DAYS="abc"` 断言回退 `7`；删除 `getBool...` 测试与未用 import。
- `SysConfigRulesTest`：改为断言 `METRIC_RAW_RETAIN_DAYS` 的 1~90 边界与 `METRIC_AGG_RETAIN_DAYS` 的 7~3650 边界，删除采集开关/间隔用例。

Run: `cd opsdeck-backend && mvn -q test -Dtest=AgentHealthProbeTest,HostMetaSyncServiceTest,SysConfigServiceTest,SysConfigRulesTest`
Expected: 编译失败（新构造器/方法不存在）。

- [ ] **Step 2: 改造 `AgentHealthProbe`**

删除 `@Scheduled`、`TICK_MS`、`lastRunAt`、`SysConfigService`、`ScheduledTaskLock` 及 tick 时间间隔判断；保留 `RoundGate`、`executor`、`runRound()`（原 `tick` 中提交探活的部分）。`runRound()` 为 `public`。

- [ ] **Step 3: 重命名并改造 `HostMetaSyncService`**

职责同原类但去掉 `@Scheduled`、`ScheduledTaskLock` 与 `syncDaily` 的锁逻辑；`runRound()` 为 `public`，内部逻辑为原 `syncDaily` 提交 `syncOne` 的部分。`@Component`。

- [ ] **Step 4: 重命名并改造 `ServerCollectService`**

去掉 `@Scheduled`、`SysConfigService`、`ScheduledTaskLock`、`lastRunAt`、`TICK_MS` 及 `aggregateLastHour/cleanupRaw/cleanupHourly` 三个方法；保留 `collectRound()`（原 `collectTick` 中去掉开关/间隔判断后的提交逻辑）为 `public`。保留 `collectOne`。类注释更新为「执行体，调度由 opsdeck-module-job 负责」。

- [ ] **Step 5: 重命名并改造 `InstanceStatusInspector`**

去掉 `@Scheduled`、`ScheduledTaskLock`；原 `check()` 改为 `public void runRound()`，保留 `AtomicBoolean running` 防并发与按服务器分组提交逻辑。

- [ ] **Step 6: 改造 `AuditLogService`**

删除 `ScheduledTaskLock` 字段/参数与锁判断；`@Scheduled(cron = "0 30 2 * * ?") public void cleanup()` 改为 `public void cleanupExpired()`，保留按 `retainDays` 分批删除逻辑。

- [ ] **Step 7: 移除 `SysConfig` 中 3 个调度键**

- `SysConfigKeys`：删除 `METRIC_COLLECT_ENABLED`、`METRIC_COLLECT_INTERVAL_SEC`、`SERVER_PROBE_INTERVAL_SEC`；`REQUIRED` 只含 `METRIC_RAW_RETAIN_DAYS`、`METRIC_AGG_RETAIN_DAYS`；`defaultInt` 只保留这两项默认值；删除 `defaultBool()`。
- `SysConfigRules`：删除上述三键的 case 与 `bool()` 方法。
- `SysConfigService`：删除 `getBool()`；`reload()` 缺项异常提示改为「系统配置缺少必需项：...，请执行数据库初始化/升级脚本」。
- `ExecutorConfig`：删除 `@EnableScheduling` 注解与 import。
- `application.yml`：删除 `spring.task.scheduling` 块（调度线程池改由 job 模块定义）；更新 `opsdeck.metric` 注释为「采集开关与间隔已迁到 opsdeck_job（ADR-019），保留天数在 opsdeck_sys_config」。

- [ ] **Step 8: 运行测试**

Run: `cd opsdeck-backend && mvn -q test -Dtest=AgentHealthProbeTest,HostMetaSyncServiceTest,SysConfigServiceTest,SysConfigRulesTest`
Expected: PASS。

- [ ] **Step 9: Commit**

```bash
git add opsdeck-backend/opsdeck-module-server opsdeck-backend/opsdeck-module-app opsdeck-backend/opsdeck-module-system opsdeck-backend/opsdeck-common opsdeck-backend/opsdeck-web
git commit -m "refactor: 业务模块移除定时调度，仅保留任务执行逻辑" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 5: `opsdeck_job` 模型、任务目录与校验规则

**Files:**
- Create in `opsdeck-backend/opsdeck-module-job/src/main/java/com/tang/wcg/opsdeck/job/`:
  - `ScheduleType.java`
  - `JobGroup.java`
  - `ScheduledJob.java`
  - `ScheduledJobMapper.java`
  - `JobKeys.java`
  - `JobDefinition.java`
  - `JobCatalog.java`
  - `JobVO.java`
  - `JobHandler.java`
  - `JobScheduleRules.java`
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/job/JobScheduleRulesTest.java`

**Interfaces:**
- Produces:
  - `enum ScheduleType { INTERVAL, CRON }`（`@EnumValue @JsonValue String code = name()`）
  - `enum JobGroup { SERVER, METRIC, INSTANCE, AUDIT }`（同上）
  - `ScheduledJob extends BaseEntity` 字段：`String jobKey; String jobName; JobGroup jobGroup; ScheduleType scheduleType; String scheduleExpr; Boolean enabled; String description;` `@TableName("opsdeck_job")`
  - `ScheduledJobMapper extends BaseMapper<ScheduledJob>`，`@Mapper`
  - `JobKeys` 常量：`SERVER_PROBE="server-probe"`、`HOST_META_SYNC="host-meta-sync"`、`METRIC_COLLECT="metric-collect"`、`METRIC_AGGREGATE="metric-aggregate"`、`METRIC_CLEANUP_RAW="metric-cleanup-raw"`、`METRIC_CLEANUP_HOURLY="metric-cleanup-hourly"`、`INSTANCE_STATUS="instance-status"`、`AUDIT_CLEANUP="audit-cleanup"`
  - `record JobDefinition(String key, String name, JobGroup group, ScheduleType type, String defaultExpr, Integer minSeconds, Integer maxSeconds, Duration lockTtl, String description)`
  - `JobCatalog.all(): List<JobDefinition>`、`JobCatalog.get(String key): JobDefinition`（不存在抛 `IllegalArgumentException`）
  - `record JobVO(Long id, String jobKey, String jobName, JobGroup jobGroup, ScheduleType scheduleType, String scheduleExpr, Boolean enabled, String description, Integer minSeconds, Integer maxSeconds, LocalDateTime nextFireTime)`
  - `interface JobHandler { String jobKey(); void execute(); }`
  - `JobScheduleRules.validate(JobDefinition, String): String`（null 合法）、`preview(JobDefinition, String, LocalDateTime): List<LocalDateTime>`、`effectiveExpr(JobDefinition, String): String`、`intervalSeconds(String): int`

- [ ] **Step 1: 写失败测试 `JobScheduleRulesTest`**

覆盖：
```java
@Test void intervalBoundaries() {
  assertNull(JobScheduleRules.validate(JobCatalog.get(JobKeys.SERVER_PROBE), "10"));
  assertNull(JobScheduleRules.validate(JobCatalog.get(JobKeys.SERVER_PROBE), "600"));
  assertEquals("服务器探活间隔必须在 10~600 秒之间",
      JobScheduleRules.validate(JobCatalog.get(JobKeys.SERVER_PROBE), "9"));
}
@Test void cronValidAndTooFrequent() {
  assertNull(JobScheduleRules.validate(JobCatalog.get(JobKeys.AUDIT_CLEANUP), "0 30 2 * * ?"));
  assertEquals("CRON 相邻两次触发间隔不能小于 60 秒",
      JobScheduleRules.validate(JobCatalog.get(JobKeys.AUDIT_CLEANUP), "* * * * * ?"));
}
@Test void invalidCronSyntax() {
  assertEquals("CRON 表达式格式不正确",
      JobScheduleRules.validate(JobCatalog.get(JobKeys.AUDIT_CLEANUP), "not-a-cron"));
}
@Test void previewReturnsNextThreeTimes() {
  List<LocalDateTime> times = JobScheduleRules.preview(
      JobCatalog.get(JobKeys.METRIC_AGGREGATE), "0 5 * * * ?",
      LocalDateTime.of(2026, 12, 30, 3, 0, 0));
  assertEquals(List.of(
      LocalDateTime.of(2026, 12, 30, 3, 5),
      LocalDateTime.of(2026, 12, 30, 4, 5),
      LocalDateTime.of(2026, 12, 30, 5, 5)), times);
}
@Test void invalidStoredExprFallsBackToDefault() {
  JobDefinition def = JobCatalog.get(JobKeys.METRIC_COLLECT);
  assertEquals("60", JobScheduleRules.effectiveExpr(def, "oops"));
  assertEquals("120", JobScheduleRules.effectiveExpr(def, " 120 "));
}
```

Run: `cd opsdeck-backend && mvn -q test -Dtest=JobScheduleRulesTest`
Expected: 编译失败（类不存在）。

- [ ] **Step 2: 实现模型与目录**

- 枚举按项目枚举约定（`@EnumValue`、`@JsonValue`、`code = name()`）。
- `JobCatalog` 8 个定义与默认值/范围：
  - server-probe：SERVER/INTERVAL/`30`/10~600/`lockTtl=null`/说明同建表脚本
  - host-meta-sync：SERVER/CRON/`0 15 3 * * ?`/null/null/30m
  - metric-collect：METRIC/INTERVAL/`60`/10~3600/null
  - metric-aggregate：METRIC/CRON/`0 5 * * * ?`/30m
  - metric-cleanup-raw：METRIC/CRON/`0 10 2 * * ?`/2h
  - metric-cleanup-hourly：METRIC/CRON/`0 20 2 * * ?`/1h
  - instance-status：INSTANCE/INTERVAL/`30`/10~600/null
  - audit-cleanup：AUDIT/CRON/`0 30 2 * * ?`/30m
- `JobScheduleRules`：
  - 空白 → `"调度表达式不能为空"`；
  - INTERVAL：先 `Integer.parseInt`，失败 `"<名称>间隔必须是整数秒"`；越界 `"<名称>间隔必须在 min~max 秒之间"`；
  - CRON：`CronExpression.parse(text)` 捕获 `IllegalArgumentException` → `"CRON 表达式格式不正确"`；用 `CronExpression.next(LocalDateTime.now())` 取 t1，再 `next(t1)` 取 t2，`Duration.between(t1, t2).getSeconds() < 60` → `"CRON 相邻两次触发间隔不能小于 60 秒"`；
  - `preview`：INTERVAL 返回空列表；CRON 从 `from` 起连续取 3 次 `next`；
  - `effectiveExpr`：trim 后校验通过则返回 trim 值，否则返回 `defaultExpr`。

- [ ] **Step 3: 运行测试**

Run: `cd opsdeck-backend && mvn -q test -Dtest=JobScheduleRulesTest`
Expected: PASS。

- [ ] **Step 4: Commit**

```bash
git add opsdeck-backend/opsdeck-module-job opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/job/JobScheduleRulesTest.java
git commit -m "feat: 新增定时任务表模型、任务目录与调度校验规则" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 6: 调度引擎、执行器、配置服务与 8 个任务处理器

**Files:**
- Create in `opsdeck-module-job/src/main/java/com/tang/wcg/opsdeck/job/`:
  - `JobSchedulingConfig.java`
  - `JobRunner.java`
  - `ScheduledJobEngine.java`
  - `ScheduledJobService.java`
  - `handler/ServerProbeJob.java`
  - `handler/HostMetaSyncJob.java`
  - `handler/MetricCollectJob.java`
  - `handler/MetricAggregateJob.java`
  - `handler/MetricCleanupRawJob.java`
  - `handler/MetricCleanupHourlyJob.java`
  - `handler/InstanceStatusJob.java`
  - `handler/AuditCleanupJob.java`
- Test:
  - `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/job/JobRunnerTest.java`
  - `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/job/ScheduledJobEngineTest.java`
  - `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/job/ScheduledJobServiceTest.java`

**Interfaces:**
- `JobSchedulingConfig`：常量 `JOB_TASK_SCHEDULER = "jobTaskScheduler"`；`@Bean(JOB_TASK_SCHEDULER) ThreadPoolTaskScheduler`，poolSize 3，threadNamePrefix `opsdeck-job-`，`setWaitForTasksToCompleteOnShutdown(true)`、`setAwaitTerminationSeconds(30)`。
- `JobRunner`：`JobRunner(ScheduledTaskLock, List<JobHandler>)`；`void run(JobDefinition def, String scheduleExpr)`。
- `ScheduledJobEngine`：
  - `ScheduledJobEngine(ScheduledJobMapper, JobRunner, @Qualifier(JOB_TASK_SCHEDULER) TaskScheduler)`
  - `@PostConstruct void start()`、`@PreDestroy void shutdown()`
  - `synchronized void reload()`（启动/写配置/轮询共用；缺少任一预置 job_key 抛 `IllegalStateException`）
  - `List<ScheduledJob> jobs()`（按 `JobCatalog.all()` 顺序返回内存快照）
  - `LocalDateTime nextFireTime(ScheduledJob job)`
- `ScheduledJobService`：
  - `List<JobVO> list()`
  - `void setEnabled(Long id, Boolean enabled)`
  - `void updateSchedule(Long id, String scheduleExpr)`
  - `List<LocalDateTime> preview(Long id, String scheduleExpr)`

- [ ] **Step 1: 写失败测试**

`JobRunnerTest`（mock `ScheduledTaskLock`、`JobHandler`）：
- `acquiresIntervalLockWithIntervalTtl`：`run(JobCatalog.get(SERVER_PROBE), "30")`；`verify(lock).tryAcquire("server-probe", Duration.ofSeconds(30))`；handler 执行一次。
- `skipsWhenLockNotAcquired`：`when(lock.tryAcquire(anyString(), any())).thenReturn(false)`；`verifyNoInteractions(handler)`。
- `cronUsesDefinitionLockTtl`：`run(JobCatalog.get(AUDIT_CLEANUP), "0 30 2 * * ?")`；`verify(lock).tryAcquire("audit-cleanup", Duration.ofMinutes(30))`。
- `swallowsHandlerException`：handler 抛 `RuntimeException`；`assertDoesNotThrow(() -> runner.run(...))`。

`ScheduledJobEngineTest`（mock `ScheduledJobMapper`、`TaskScheduler`；用真实 `JobRunner` + mock lock + 8 个 mock handler 或 lambda handlers）：
- `startupFailsWhenPresetJobMissing`：`selectList` 返回少一行（7 行）；`assertThrows(IllegalStateException.class, engine::reload)`，异常消息包含缺失的 `job_key`。
- `disabledJobIsNotScheduled`：8 行中 `server-probe` enabled=false；`engine.reload()`；`verify(scheduler, never()).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class))`。
- `reloadReschedulesWhenOnlyScheduleExprChanges`：首次 reload 所有行；修改 `metric-collect` 的 `scheduleExpr` 为 `"120"` 再次 reload；验证第一次返回的 `ScheduledFuture.cancel(false)` 被调用，且 `scheduleWithFixedDelay` 被第二次调用（参数 `Duration.ofSeconds(120)`）。
- `invalidStoredExprFallsBackToDefault`：`metric-collect.scheduleExpr="oops"`；reload 后 `engine.jobs()` 中该行 `scheduleExpr` 为 `"60"`。

`ScheduledJobServiceTest`（mock `ScheduledJobMapper`、`ScheduledJobEngine`）：
- `updateScheduleRejectsOutOfRange`：`updateSchedule(id, "5")` 对 metric-collect 抛 `BizException`；`verify(mapper, never()).updateById(any())`，`verify(engine, never()).reload()`。
- `updateSchedulePersistsAndReloads`：`updateSchedule(id, " 120 ")`；捕获 `updateById` 的 `ScheduledJob` 断言 `scheduleExpr=="120"`；`verify(engine).reload()`。
- `setEnabledUpdatesAndReloads`：`setEnabled(id, false)`；断言 `enabled=false` 与 `engine.reload()`；`enabled == null` 抛 `BizException`。
- `previewReturnsCronTimes`：对 `metric-aggregate` 调 `preview(id, "0 5 * * * ?")` 返回 3 个时间；非法表达式抛 `BizException`。

Run: `cd opsdeck-backend && mvn -q test -Dtest=JobRunnerTest,ScheduledJobEngineTest,ScheduledJobServiceTest`
Expected: 编译失败（类不存在）。

- [ ] **Step 2: 实现 `JobSchedulingConfig`、`JobRunner`**

- `JobRunner` 构造时把 `List<JobHandler>` 按 `jobKey()` 建 `Map`；`run`：
  1. `running.computeIfAbsent(def.key(), ...)` `AtomicBoolean`，`compareAndSet(false,true)` 失败则 debug 日志后返回；
  2. `ttl = INTERVAL ? Duration.ofSeconds(intervalSeconds(scheduleExpr)) : def.lockTtl()`；
  3. `taskLock.tryAcquire(def.key(), ttl)` 为 false 直接返回；
  4. 找到 handler 执行 `execute()`，异常捕获打 `log.error("定时任务执行失败 job={}", def.key(), e)`；
  5. `finally` 释放 `AtomicBoolean`。

- [ ] **Step 3: 实现 `ScheduledJobEngine`**

- `start()`：`reload()`；`scheduler.scheduleWithFixedDelay(this::poll, Duration.ofSeconds(15))` 保存 `pollFuture`。
- `reload()`：查询 `opsdeck_job` 全部行按 id 升序；按 `jobKey` 建 Map；遍历 `JobCatalog.all()`：
  - 缺行 → 抛 `IllegalStateException("定时任务配置缺少预置项：" + key + "，请执行数据库初始化/升级脚本")`；
  - `effectiveExpr(def, row.scheduleExpr)` 与库值不同 → `log.error("定时任务 {} 的调度表达式 {} 非法，暂按默认值 {} 运行", ...)`，并把内存行 `scheduleExpr` 设为有效值；
  - 对比 `cache` 中旧行的 `enabled`/`scheduleExpr`，有变化或首次 → `scheduleJob`；
  - 更新 `cache`。
- `scheduleJob(row, def)`：取消旧 future（`cancel(false)` 并移除）；未启用删除 `nextFireTimes` 返回；
  - INTERVAL：`int sec = intervalSeconds(expr)`；`Instant start = Instant.now().plusSeconds(sec)`；`futures.put(key, scheduler.scheduleWithFixedDelay(task, start, Duration.ofSeconds(sec)))`；`nextFireTimes.put(key, LocalDateTime.now().plusSeconds(sec))`；task 执行 `runner.run(def, expr)` 后在 finally 把 `nextFireTimes` 更新为 `now + sec`。
  - CRON：`futures.put(key, scheduler.schedule(task, new CronTrigger(expr)))`；task 执行 `runner.run(def, expr)`。
  - future 为空时（测试 mock 返回 null）允许跳过 put。
- `jobs()`：按 `JobCatalog.all()` 顺序取 cache 中行（返回副本列表，避免外部修改缓存实体）。
- `nextFireTime(job)`：未启用返回 null；CRON 用 `CronExpression.parse(expr).next(LocalDateTime.now())`；INTERVAL 返回 `nextFireTimes.getOrDefault(key, LocalDateTime.now().plusSeconds(sec))`。
- `poll()`：try `reload()` catch 打 `log.warn("定时任务配置刷新失败：{}", e.getMessage())`。
- `shutdown()`：取消所有 futures 与 pollFuture。

- [ ] **Step 4: 实现 `ScheduledJobService`**

- `list()`：遍历 `engine.jobs()`，查 `JobCatalog.get(key)` 得 min/max，返回 `JobVO`（id、名称、分组、类型、表达式、启用、说明、min/max、`engine.nextFireTime(row)`）。
- `loadJob(Long id)`：id 为 null → `BizException.paramError("任务 ID 不能为空")`；`mapper.selectById(id)` 为 null → `"定时任务不存在"`。
- `setEnabled`：enabled 为 null → `"启用状态不能为空"`；更新 entity `enabled` 后 `mapper.updateById(row)`，再 `engine.reload()`。
- `updateSchedule`：加载行与 def；`JobScheduleRules.validate(def, scheduleExpr)` 非 null → 抛 `BizException.paramError(error)`；trim；INTERVAL 规范化为整数字符串；更新 `scheduleExpr`；`mapper.updateById`；`engine.reload()`。
- `preview`：加载行与 def；validate 非 null 抛 paramError；返回 `JobScheduleRules.preview(def, expr.trim(), LocalDateTime.now())`。

- [ ] **Step 5: 实现 8 个 handler（`@Component`）**

| 类 | jobKey | 调用 |
|---|---|---|
| ServerProbeJob | `JobKeys.SERVER_PROBE` | `agentHealthProbe.runRound()` |
| HostMetaSyncJob | `HOST_META_SYNC` | `hostMetaSyncService.runRound()` |
| MetricCollectJob | `METRIC_COLLECT` | `serverCollectService.collectRound()` |
| MetricAggregateJob | `METRIC_AGGREGATE` | `metricService.aggregateHour(LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.HOURS))` |
| MetricCleanupRawJob | `METRIC_CLEANUP_RAW` | `metricService.cleanupRaw()` |
| MetricCleanupHourlyJob | `METRIC_CLEANUP_HOURLY` | `metricService.cleanupHourly()` |
| InstanceStatusJob | `INSTANCE_STATUS` | `instanceStatusInspector.runRound()` |
| AuditCleanupJob | `AUDIT_CLEANUP` | `auditLogService.cleanupExpired()` |

- [ ] **Step 6: 运行测试**

Run: `cd opsdeck-backend && mvn -q test -Dtest=JobRunnerTest,ScheduledJobEngineTest,ScheduledJobServiceTest`
Expected: PASS。

- [ ] **Step 7: Commit**

```bash
git add opsdeck-backend/opsdeck-module-job opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/job
git commit -m "feat: 实现定时任务调度引擎、动态配置与内置任务处理器" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 7: Controller 接口、权限目录与安全测试

**Files:**
- Create: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/system/ScheduledJobController.java`
- Modify: `opsdeck-backend/opsdeck-module-system/src/main/java/com/tang/wcg/opsdeck/system/permission/PermissionCatalog.java`
- Modify: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/system/SystemController.java`（注释：系统配置只剩保留天数）
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/web/system/ScheduledJobControllerTest.java`

**Interfaces:**
- Consumes: `ScheduledJobService`（Task 6）
- Produces API：
  - `GET /api/system/job/list` → `Result<List<JobVO>>`
  - `POST /api/system/job/setEnabled` body `{ "id": "...", "enabled": true }` → `Result<Void>`
  - `POST /api/system/job/updateSchedule` body `{ "id": "...", "scheduleExpr": "..." }` → `Result<Void>`
  - `POST /api/system/job/preview` body `{ "id": "...", "scheduleExpr": "..." }` → `Result<List<LocalDateTime>>`
- 权限：`menu:system:job`，父节点 `menu:system`，路由 `/system/jobs`，组件 `system/JobView`，图标 `Timer`，排序 6。

- [ ] **Step 1: 写 Controller 测试（先失败）**

`ScheduledJobControllerTest` 用 `@WebMvcTest(controllers = ScheduledJobController.class, excludeFilters = ...AuditLogFilter.class)` + `SecurityConfig` 等（参照 `SystemControllerSecurityTest`），mock `ScheduledJobService`：
- 普通用户（`superAdmin=false`, perms `Set.of("menu:server")`）调 `GET /api/system/job/list` → HTTP 403，`$.code == 40300`。
- 超级管理员调 `GET /api/system/job/list`（stub 返回 1 条 JobVO）→ HTTP 200，`$.code == 0`，`$.data[0].jobKey == "server-probe"` 且 `id` 字段是字符串。
- 超级管理员调 `POST /api/system/job/setEnabled` body `{"id":"1","enabled":false}` → verify `service.setEnabled(1L, false)`。
- 超级管理员调 `POST /api/system/job/updateSchedule` body `{"id":"3","scheduleExpr":"120"}` → verify `service.updateSchedule(3L, "120")`。

Run: `cd opsdeck-backend && mvn -q test -Dtest=ScheduledJobControllerTest`
Expected: 编译失败。

- [ ] **Step 2: 实现 `ScheduledJobController`**

`@RestController @RequestMapping("/api/system/job") @RequiredArgsConstructor @PreAuthorize("hasRole('SUPER_ADMIN')")`；嵌套 record：`EnableRequest(Long id, Boolean enabled)`、`ScheduleRequest(Long id, String scheduleExpr)`（预览复用 `ScheduleRequest`）。方法返回 `Result.ok(...)` / `Result.ok()`。

- [ ] **Step 3: 权限目录新增节点**

`PermissionCatalog` 在 `menu:system:dept` 之后、`menu:system:audit` 之前增加：
```java
def("menu:system:job", "定时任务", PermissionType.MENU, "menu:system", "/system/jobs", "system/JobView", "Timer", 6),
```

- [ ] **Step 4: 更新 SystemController 注释**

`config()` 注释改为「系统设置读取：指标保留天数（ADR-016）」。

- [ ] **Step 5: 运行测试**

Run: `cd opsdeck-backend && mvn -q test -Dtest=ScheduledJobControllerTest`
Expected: PASS。

- [ ] **Step 6: Commit**

```bash
git add opsdeck-backend/opsdeck-web opsdeck-backend/opsdeck-module-system
git commit -m "feat: 新增定时任务管理接口与菜单权限" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 8: 前端定时任务页面

**Files:**
- Modify: `opsdeck-ui/src/api/system.js`
- Modify: `opsdeck-ui/src/constants/status.js`
- Modify: `opsdeck-ui/src/components/QueryTable.vue`（新增 `paginated` prop）
- Modify: `opsdeck-ui/src/router/index.js`
- Create: `opsdeck-ui/src/views/system/JobView.vue`
- Create: `opsdeck-ui/src/views/system/JobScheduleDialog.vue`
- Modify: `opsdeck-ui/src/views/system/SystemSettingsView.vue`
- Test: `opsdeck-ui/src/views/system/JobView.test.js`、`opsdeck-ui/src/views/system/JobScheduleDialog.test.js`

**Interfaces:**
- Consumes API Task 7、`JobVO` 字段、`menu:system:job`。
- Produces 页面 `/system/jobs`。

- [ ] **Step 1: API 与常量**

`src/api/system.js` 追加：
```js
// ---- 定时任务 ----
export function jobList() { return request.get('/system/job/list') }
export function setJobEnabled(data) { return request.post('/system/job/setEnabled', data) }
export function updateJobSchedule(data) { return request.post('/system/job/updateSchedule', data) }
export function previewJobSchedule(data) { return request.post('/system/job/preview', data) }
```
`src/constants/status.js` 追加：
```js
export const JOB_GROUP = {
  SERVER: { label: '服务器', tag: 'primary' },
  METRIC: { label: '指标', tag: 'success' },
  INSTANCE: { label: '实例', tag: 'warning' },
  AUDIT: { label: '台账', tag: 'info' }
}
export const SCHEDULE_TYPE = {
  INTERVAL: { label: '固定间隔', tag: 'info' },
  CRON: { label: 'Cron', tag: 'primary' }
}
```
`SystemSettingsView.vue`：从 `DEFAULTS`/`LABELS`/`RANGES` 移除 `metric.collect.enabled`、`metric.collect.interval.sec`、`server.probe.interval.sec`；`PageContainer` description 改为「指标保留天数改完即时生效，不需要重启平台」。

- [ ] **Step 2: `QueryTable` 支持无分页列表**

`QueryTable.vue` props 增加 `paginated: { type: Boolean, default: true }`；模板分页条件改为 `v-if="paginated && total > 0"`。现有测试应保持通过。

- [ ] **Step 3: 注册路由**

`router/index.js` 在 `system/audit` 之前插入：
```js
{
  path: 'system/jobs',
  name: 'system-job',
  component: () => import('../views/system/JobView.vue'),
  meta: { title: '定时任务', perm: 'menu:system:job' }
},
```

- [ ] **Step 4: 写失败 UI 测试**

`JobView.test.js`：
- mock `../../api/system`：`jobList`、`setJobEnabled`、`updateJobSchedule`、`previewJobSchedule`；mock `vue-router` 的 `useRoute`；使用真实 ElementPlus，`global.stubs: { teleport: true }`。
- 用例 1「加载并展示 8 个任务」：`jobList` 返回含 server-probe（INTERVAL, "30", enabled true, nextFireTime "2026-12-30 10:00:00"）与 metric-collect 的列表；断言文本包含「服务器探活」、分组「服务器」、频率「每 30 秒」、下次执行时间。
- 用例 2「普通任务直接切换启停」：点击 metric-collect 行的 `el-switch`；断言 `setJobEnabled` 调用 `{ id: '3', enabled: false }` 并重新加载。
- 用例 3「核心任务停用需二次确认，取消不调用」：`vi.spyOn(ElMessageBox, 'confirm').mockRejectedValue('cancel')`；切换 server-probe 开关；断言 `ElMessageBox.confirm` 被调用且 `setJobEnabled` 未调用；再次 mock resolve 后调用成功。
- 用例 4「打开编辑频率弹窗」：点击 metric-collect 行「编辑频率」按钮；断言弹窗显示指标采集与当前频率。

`JobScheduleDialog.test.js`：
- 传入 CRON 任务 `audit-cleanup`，点击「预览执行时间」调用 `previewJobSchedule({ id, scheduleExpr })` 并渲染返回的时间；点击「确定」调用 `updateJobSchedule` 并派发 `submitted`。
- 传入 INTERVAL 任务显示数字输入且范围受 `minSeconds`/`maxSeconds` 约束。

Run: `cd opsdeck-ui && npm test -- --run src/views/system/JobView.test.js src/views/system/JobScheduleDialog.test.js`
Expected: 失败（页面组件不存在）。

- [ ] **Step 5: 实现 `JobView.vue`**

- `PageContainer` description="管理系统定时任务的启停与执行频率，变更即时生效"；`#extra` 放「刷新」按钮。
- `QueryTable` 使用 `:paginated="false"`、`:page-sizes="[20]"`，`fetch` 调 `jobList()` 返回 `{ list, total: list.length }`；`ref` 暴露 reload。
- 列：`jobName`（插槽显示名称 + 说明小字，颜色用 `var(--od-text-secondary)`）、`jobGroup`（`StatusTag :map="JOB_GROUP"`）、`scheduleType`（`StatusTag :map="SCHEDULE_TYPE"`）、`scheduleExpr`（mono；INTERVAL 显示 `每 {{ row.scheduleExpr }} 秒`，CRON 显示原文）、`nextFireTime`（mono）、`enabled`（`showOverflowTooltip:false`，`el-switch`，`:loading` 防止重复点击）、`actions`（编辑频率按钮）。
- 切换启停：`CORE_JOBS = ['server-probe', 'instance-status']`；停用核心任务先 `await ElMessageBox.confirm('停用后服务器在线状态/实例异常退出将不再自动更新，确认停用？', '停用定时任务', { type: 'warning' })`，取消直接 return；成功后 `ElMessage.success('已更新')` 并 `tableRef.value?.reload()`；接口失败不改变开关状态（`:model-value` 不用 `v-model`）。
- 编辑：点击「编辑频率」设置 `editingJob.value = row`，`dialogVisible.value = true`；`@submitted` 后 reload。

- [ ] **Step 6: 实现 `JobScheduleDialog.vue`**

- Props `modelValue`、`job`；emit `update:modelValue`、`submitted`。
- 使用 `FormDialog`（width `md`、title「编辑频率」、`:submit="save"`、`:form-ref="formRef"`）。
- INTERVAL：`el-form-item label="间隔（秒）"` + `el-input-number`（`:min="job.minSeconds"`、`:max="job.maxSeconds"`、controls-position right）；下方提示 `允许 {{ job.minSeconds }}~{{ job.maxSeconds }} 秒`。
- CRON：`el-input v-model="form.scheduleExpr" placeholder="0 15 3 * * ?"`；提示「Spring 6 段 cron 表达式，相邻两次触发间隔不能小于 60 秒」；`#footer-extra` 放「预览执行时间」按钮，点击调用 `previewJobSchedule({ id: job.id, scheduleExpr: form.scheduleExpr })` 并把返回时间显示在表单下方（`.mono` 列表），失败由拦截器提示。
- `save()`：`updateJobSchedule({ id: job.id, scheduleExpr: String(form.value).trim() })`；不吞异常（交给 FormDialog 保持弹窗打开）。
- 表单 `rules`：必填、INTERVAL 数值范围校验。

- [ ] **Step 7: 运行前端测试与检查**

Run: `cd opsdeck-ui && npm run lint && npm test && npm run build`
Expected: 全部通过，build 成功。

- [ ] **Step 8: Commit**

```bash
git add opsdeck-ui
git commit -m "feat: 新增系统管理定时任务页面，支持启停与频率配置" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 9: 全量验证与收尾

**Files:**
- 如验证发现偏差，修正对应文件并在技术设计 15.12 记录。

- [ ] **Step 1: 后端全量测试**

Run: `cd opsdeck-backend && mvn test`
Expected: BUILD SUCCESS，全部测试通过。

- [ ] **Step 2: 前端全量检查**

Run: `cd opsdeck-ui && npm run lint && npm test && npm run build`
Expected: 全部通过。

- [ ] **Step 3: 检查残留进程与工作区**

Run: `git status --short`；确认无测试遗留进程（`mvn test` 与 `npm test` 均前台执行）。
Expected: 工作区仅包含计划内改动，无临时文件。

- [ ] **Step 4: Commit 收尾（如有修正）**

```bash
git add -A
git commit -m "chore: 定时任务模块全量验证与收尾" -m "Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

## Self-Review

- **Spec coverage:** 模块独立（Task 3/4/6）、8 任务与表（Task 2/5）、启停与频率/预览/下次执行时间（Task 6/7/8）、多实例 15 秒轮询与立即重排（Task 6）、互斥锁（Task 6）、权限（Task 7）、sys_config 移除与旧键清理（Task 2/4）、文档与术语（Task 1、CONTEXT.md 已更新）、测试与验证（Task 4-9）。
- **Type consistency:** 方法名在 Task 4/6/7 间一致（`runRound`/`collectRound`/`cleanupExpired`、`ScheduledJobService` 方法签名、JobVO 字段与前端一致）。
- **Review Focus 对应测试:** 轮询仅变化重排（Engine 测试）、停用不中断（`cancel(false)` 实现 + 引擎重排测试）、坏表达式回退（Engine 测试）、并发跳过（Runner 测试）、核心任务二次确认（JobView 测试）、权限 403（Controller 测试）、CRON 最小间隔（Rules 测试）。
