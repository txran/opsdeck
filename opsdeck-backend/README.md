# opsdeck-backend 后端平台

OpsDeck 平台的服务端：服务器管理、Agent 接入、JDK 扫描、指标采集、服务与版本管理、实例编排、部署执行。

## 模块

按功能域拆业务模块，业务模块只做到 Service 层；所有 HTTP 接口集中在总项目模块。

```
opsdeck-backend/
├── pom.xml                 父工程：统一依赖版本、模块聚合
├── opsdeck-common/         公共：统一返回、异常、MyBatis-Plus、国密加解密、命令与路径校验
├── opsdeck-module-system/  权限管理模块：用户、角色、权限、部门、环境、操作台账
├── opsdeck-module-server/  服务器功能模块：接入通道（SSH/Agent）、JDK、指标、Agent 探活
├── opsdeck-module-app/     服务管理功能模块：服务、版本、实例、部署、发布记录、看板
├── opsdeck-module-job/     定时任务模块：任务定义、调度引擎、配置管理与执行锁
└── opsdeck-web/            总项目模块：Controller、启动类、application.yml、打包
```

依赖方向严格单向：`opsdeck-web → opsdeck-module-job → opsdeck-module-app → opsdeck-module-server → opsdeck-module-system → opsdeck-common`。反向依赖会在编译期失败，这是模块划分的主要作用——防止「部署逻辑」直接调用「SSH 细节」这类越界。

### 模块职责边界（功能归属速查）

| 模块 | 负责 | 不负责 |
|---|---|---|
| `opsdeck-common` | 统一返回/异常、`BaseEntity`、MyBatis 配置、线程池、Redis/国密/路径/命令工具、`RoundGate`/`ScheduledTaskLock`、工作目录 | 任何业务实体、Service、Controller、专有 Mapper |
| `opsdeck-module-system` | 登录/令牌/改密/切换范围、用户、角色、权限目录（`PermissionCatalog`）、部门与环境、授权范围、`DataScopeService`、操作台账（写入队列/查询/清理执行体） | 服务器/服务/部署等业务数据；系统管理 Controller |
| `opsdeck-module-server` | 服务器与端口池、SSH/Agent 通道、Agent 注册/安装/资产、JDK、探活与主机同步执行体、指标读写/聚合/清理、`opsdeck_sys_config` 标量参数（`...system.config`） | 服务/版本/实例/部署编排；定时调度 |
| `opsdeck-module-app` | 服务定义、版本库、实例、启停、部署任务与步骤、发布记录、看板 | SSH/Agent 细节（复用 server）；权限模型（复用 system） |
| `opsdeck-module-job` | 定时任务目录与规则、`opsdeck_job` 模型、调度引擎、执行锁、配置服务、`JobHandler` 编排 | 业务执行逻辑（留在各域 Service）、Controller、新建/删除任务 |
| `opsdeck-web` | 全部 Controller、启动类、安全配置与过滤器、`application.yml`、打包 | 业务规则、Mapper 查询、实体定义 |

完整依赖矩阵、新增功能归属决策顺序、前端目录职责与 Agent 类职责见 [`docs/02-设计/模块职责与功能归属.md`](../docs/02-设计/模块职责与功能归属.md)。新增功能先对号入座，跨模块反向依赖先确认再调整。

> 项目尚未上线：修改已有功能不考虑兼容性与数据迁移，直接按最终正确设计改，不保留旧字段/旧配置/旧接口的过渡兼容逻辑。

两条分层硬约束：

1. **业务模块里没有 `@RestController`**，也不依赖 Servlet API（`MultipartFile` 是唯一例外，上传接口的入参类型）。
2. **Controller 里没有 Mapper 和查询构造**，取数一律经 Service。

## 包结构

| 模块 | 包 | 关键类 |
|---|---|---|
| `opsdeck-common` | `...common.result` | `Result`、`PageResult`、`ResultCode` |
| | `...common.exception` | `BizException`、`GlobalExceptionHandler` |
| | `...common.mybatis` | `BaseEntity`、`MetaObjectHandler` |
| | `...common.util` | `CryptoUtil`（SM4）、`Sm2Util`、`Sm3Util`、`CommandGuard`、`PathUtil` |
| `opsdeck-module-server` | `...server.manage` | `ServerService`、`Server`、`ServerMapper` |
| | `...server.channel` | `RemoteChannel` 及 `SshChannel` / `AgentHttpChannel`、`CommandTemplates` |
| | `...server.jdk` | `JdkScanService`、`ServerJdk` |
| | `...server.metric` | `MetricService`、`ServerCollectService`、`ServerMetric` |
| | `...server.agent` | `AgentService`、`AgentHealthProbe`、`HostMetaSyncService`、`AgentAssetService` |
| `opsdeck-module-app` | `...application.app` | `AppService`、`App`、`AppVO` |
| | `...application.version` | `AppVersionService`、`AppVersion` |
| | `...application.instance` | `InstanceService`、`InstanceOperator`、`AppInstance` |
| | `...application.deploy` | `DeployService`、`DeployWorker`、`step/*Step` |
| | `...application.release` | `ReleaseRecordService`、`ReleaseRecord` |
| | `...application.dashboard` | `DashboardService` |
| `opsdeck-module-job` | `...job` | `ScheduledJob`、`JobCatalog`、`JobScheduleRules`、`ScheduledJobEngine`、`JobRunner`、`handler/*Job` |
| `opsdeck-web` | `...web.server` | `ServerController`（`/api/server`） |
| | `...web.agent` | `AgentController`（`/api/agent/v1`）、`AgentAssetController` |
| | `...web.service` | `ServiceController`（`/api/service`）、`VersionController`（`/api/service/version`）、`ReleaseController`（`/api/service/release`） |
| | `...web.instance` | `InstanceController`（`/api/instance`）、`ServerInstanceController`（`/api/server/instanceList`） |
| | `...web.deploy` / `...web.dashboard` | `DeployController`（`/api/deploy`）、`DashboardController`（`/api/dashboard`） |
| | `...web.system` | `SystemController`（`/api/system`，含自检、SM2 公钥、系统设置）、`ScheduledJobController`（`/api/system/job`） |

`ServerInstanceController` 的 URL 是 `/api/server/instanceList`，但包在 `web.instance`：接口层按数据归属分包，避免服务器模块为迎合路径前缀而反向依赖服务管理模块。

接口层已统一到 `web.service` 与 `/api/service/*`；实体类名仍保留 `App*`，这是表设计第十二章的有意约定（避免与分层里的 Service 混淆），字段名已与 `service_*` 对齐。

**接口路径规则**（设计文档 8.1）：`/api/{模块}/{动作}`，路径里不含 `{id}`，参数走 query 或 body，读用 `GET`、写一律 `POST`。这样每个接口在访问日志里是一串固定字符，排障时一个 `grep` 就能定位，不需要按 ID 去模糊匹配。

### 定时任务开发规则

后续所有定时任务统一由 `opsdeck-module-job` 管理，启停与频率在系统管理「定时任务」页面控制，遵循模块化约定：

1. 在 `JobKeys` 增加任务键，在 `JobCatalog` 注册任务定义（名称、分组、默认表达式、INTERVAL 范围或 CRON 锁窗口、说明）。
2. 在 `opsdeck-module-job` 的 `handler` 包新增 `JobHandler` 实现，调用业务模块的 Service 方法；业务模块只提供执行方法，**不写 `@Scheduled`、不自行加锁、不新增开关/间隔配置项**。
3. 在 `opsdeck_schema.sql`、`opsdeck_schema_verify.sql`（如需）与 `upgrade/` 增量脚本补齐 `opsdeck_job` 预置行，同步更新数据库表设计文档。
4. 调度、15 秒配置轮询、多实例 Redis 互斥锁由 `ScheduledJobEngine` / `JobRunner` 自动接管，任务处理器不重复实现；页面自动展示新任务，无需另做管理页面或配置页。
5. 新增任务按需补单元测试（校验规则、处理器调用目标、引擎排程行为）。

## 构建与运行

```bash
# 在 opsdeck-backend 目录下
mvn clean package -DskipTests
java -jar opsdeck-web/target/opsdeck-web.jar
```

> 平台的 `.work` 目录（jar 制品、Agent 安装包、临时文件）跟着 **jar 所在目录**走。部署时把 `opsdeck-web.jar` 放到固定目录（如 `/opt/opsdeck`）再启动，不要直接跑 `target/` 下的那份，否则上传的 jar 会落在构建目录里。

环境要求：JDK 21、MySQL 8.0、Redis 6+。

建库脚本在仓库的 `../docs/03-数据库/sql/`（不属于本工程，本工程启动时不会自动改表）。

## 配置

敏感值可以由环境变量覆盖；当前 `application.yml` 的默认值指向内网测试环境（用户明确要求直接写入，生产部署请务必用环境变量覆盖）：

| 变量 | 说明 | 默认 |
|---|---|---|
| `OPSDECK_DB_URL` | JDBC 地址 | `jdbc:mysql://192.168.5.200:18306/opsdeck?...` |
| `OPSDECK_DB_USER` / `OPSDECK_DB_PASSWORD` | 数据库账号 | 内网测试账号（见 `application.yml`） |
| `OPSDECK_REDIS_HOST` / `OPSDECK_REDIS_PORT` / `OPSDECK_REDIS_PASSWORD` | Redis | `192.168.5.200` / `18379` / 内网测试口令 |
| `OPSDECK_CRYPTO_KEY` | 主密钥，≥16 字符，经 SM3 派生 SM4 密钥 | 内置测试密钥 |
| `OPSDECK_SM2_PRIVATE_KEY` | SM2 私钥（64 位十六进制），解密前端口令；不配则每次启动随机生成 | 空 |
| `OPSDECK_SM2_PUBLIC_KEY` | SM2 公钥（04 开头的 130 位十六进制），留空由私钥推导 | 空 |
| `OPSDECK_SERVER_ADDRESS` | 监听地址 | `127.0.0.1` |

**`OPSDECK_CRYPTO_KEY` 一旦用于加密任何服务器凭证就不能再改**，改了旧密文全部解不开，需要重新录入所有 SSH 密码与 Agent 令牌。

## 凭证加密（国密）

| 算法 | 用途 | 实现 |
|---|---|---|
| SM4-128/GCM | SSH 密码、私钥、私钥口令、Agent 令牌落库加密 | `CryptoUtil`，密文 `v2:Base64(IV+密文+标签)` |
| SM3 | 派生 SM4 密钥；Agent 注册码存摘要 | `Sm3Util`，摘要 `sm3:<64 位十六进制>` |
| SM2 | 浏览器 → 平台的口令传输加密（C1C3C2） | `Sm2Util`，密文 `SM2:<hex>` |

- 依赖：BouncyCastle `bcprov-jdk18on`，只用轻量 API，不注册 JCE Provider。
- 前端取公钥：`GET /api/system/crypto`；后端同时接受明文口令，脚本直连可直接传。
- 兼容：改造前的 `v1:`（AES-256-GCM）保留只读解密，编辑保存即改写为 `v2:`。
- **Agent 令牌从摘要改回密文（v0.10）**：平台要带令牌主动调 Agent，摘要不可还原，因此令牌改用 SM4 密文；升级脚本把存量 `sm3:` 置空，旧 Agent 需重新注册。注册码仍只存摘要——它只在注册那一次用，不需要还原。
- 不在范围内：`OPSDECK_DB_PASSWORD`、`OPSDECK_REDIS_PASSWORD` 是驱动连接参数，必须明文，靠环境变量与机器权限保护。

## 关键约定

| 约定 | 做法 | 原因 |
|---|---|---|
| ID 输出 | 所有 `Long id` 序列化为字符串 | 雪花 ID 19 位，超出 JS 安全整数（2^53），前端会丢精度导致接口 404 |
| 裸 ID 返回 | 新建类接口返回 `Result<String>` | 同上，避免前端收到数字 |
| 逻辑删除 | `deleted` 删除时写本行主键，唯一索引带 `deleted` | 同名记录可反复删除重建，见表设计 2.4 |
| 枚举落库 | `@EnumValue` 存枚举名，`@JsonValue` 输出同名 | 查库与日志可读，前后端共用一套常量 |
| 远程执行 | 只经 `RemoteChannel` 接口，不在业务层写 shell | SSH 与 Agent 两条通道可替换，命令由 `CommandTemplates` 集中管控 |
| Agent 调用 | 平台直连 HTTP，只调白名单接口，参数只有路径和数字 | 目标机上不执行平台传来的任意命令；无任务队列，调用结果即时返回 |
| 事务边界 | 事务只包住「写库」，远程调用放在事务外 | 部署步骤耗时数十秒，长时间持锁会拖垮连接池 |

## 启动自检

启动日志里会打出三类定时任务的注册情况，可用于确认装配正确：

- 指标采集与小时聚合（分钟级 / 小时级），间隔从 `opsdeck_sys_config` 读取
- 实例状态巡检（判定 `ABNORMAL_EXIT`）
- Agent 探活（连续失败达阈值置失联，不再依赖心跳上报）

若某类任务没有出现，先查 `ExecutorConfig` 的线程池与 `@Scheduled` 的 cron 配置。
