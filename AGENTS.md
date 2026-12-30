# AGENTS.md

本文件是 AI 协作入口，只写硬约束与权威文档指针。细节以被指文档为准，不在此重复；文档与代码冲突时先指出冲突，不要默默选边。

## 项目概览

OpsDeck 是内网 Java 微服务运维平台：管理「服务器 → 服务 → 版本 → 实例」，支持部署、启停重启、日志、回滚与指标监控。三个独立工程，无父级聚合，改动互不影响：

| 工程 | 技术栈 | 入口文档 |
|---|---|---|
| `opsdeck-backend` | Spring Boot 3.5 / Java 21 / MyBatis-Plus / MySQL 8 / Redis | `opsdeck-backend/README.md` |
| `opsdeck-agent` | Java 21 单 jar + jlink，无 Spring，手写 `HttpServer` | `opsdeck-agent/README.md` |
| `opsdeck-ui` | Vue 3（JS，非 TS）+ Element Plus + ECharts + Vite | `opsdeck-ui/README.md` |

术语以 `CONTEXT.md` 为准（部门、环境、授权范围、当前上下文、数据权限、服务、版本、实例、服务器、纳管、定时任务等）。
需求、设计、表结构的权威文档：

- 需求：`docs/01-需求/微服务运维管理平台一期PRD.md`、`docs/01-需求/微服务运维管理平台二期PRD-权限管理.md`
- 设计：`docs/02-设计/微服务运维管理平台-技术设计文档.md`（ADR、工程结构、关键流程、第十六章权限管理）
- 数据库：`docs/03-数据库/数据库表设计.md`（20 张表的唯一权威描述）
- 前端：`docs/02-设计/前端开发规范.md`
- 模块职责（功能归属速查）：`docs/02-设计/模块职责与功能归属.md`
- 已接受决策：`docs/adr/0001-department-owned-environment-and-single-scope.md`

### 功能归属速查

新增或修改功能先按 `docs/02-设计/模块职责与功能归属.md` 对号入座：

| 模块 | 负责 |
|---|---|
| `opsdeck-common` | 统一返回/异常、MyBatis 基类、工具、线程池与公共并发组件；不放业务 |
| `opsdeck-module-system` | 登录与令牌、用户、角色、权限目录、部门与环境、授权范围/数据范围、操作台账 |
| `opsdeck-module-server` | 服务器、SSH/Agent 通道与注册、JDK、探活与主机同步执行体、指标采集/聚合/清理、平台标量配置 `opsdeck_sys_config` |
| `opsdeck-module-app` | 服务、版本库、实例、启停、部署任务、发布记录、看板 |
| `opsdeck-module-job` | 定时任务目录/规则/引擎/执行锁/Handler；启停与频率统一在系统管理「定时任务」页 |
| `opsdeck-web` | 全部 Controller、启动类、安全与过滤配置、`application.yml`、打包；不写业务 |
| `opsdeck-ui` | 按 `api/` 域与 `views/` 页面域拆分；通用组件放 `components/`，状态映射放 `constants/status.js` |
| `opsdeck-agent` | 本机常驻 HTTP 服务与 `/exec` 白名单操作；不连库、不做业务编排 |

## 常用命令

```bash
# 后端（JDK 21；在 opsdeck-backend 下）
mvn clean package -DskipTests
mvn test
java -jar opsdeck-web/target/opsdeck-web.jar

# Agent（在 opsdeck-agent 下；打包需要 Docker，x64 / arm64 各一次）
./build.sh x64
./build.sh arm64
mvn test

# 前端（在 opsdeck-ui 下）
npm install
npm run dev        # 5173，/api 代理到 127.0.0.1:8080
npm run lint
npm test
npm run build
```

运行测试后结束相关进程，不留下后台服务。改动完成前按对应工程的检查命令验证：后端/Agent `mvn test`，前端 `npm run lint && npm test && npm run build`。

## 后端硬约束

- 模块依赖单向：`opsdeck-web → opsdeck-module-job → opsdeck-module-app → opsdeck-module-server → opsdeck-module-system → opsdeck-common`；`opsdeck-module-job` 是定时任务模块，业务模块不写 `@Scheduled`。不可反向依赖。
- 定时任务统一放 `opsdeck-module-job`，由系统管理「定时任务」页面统一启停与配置频率：新增任务在 `JobCatalog` / `JobKeys` 注册，编写对应 `JobHandler` 调用业务 Service，并在 `opsdeck_job` 主脚本与增量脚本补预置行；业务模块只暴露执行方法，不写 `@Scheduled`、不加独立开关/间隔配置、不另做管理页面。
- 业务模块只到 Service 层，不含 `@RestController`、不依赖 Servlet API（`MultipartFile` 除外）；Controller 不直接调 Mapper，取数一律经 Service。
- 新功能若要跨模块，先确认依赖方向，越界逻辑放 `opsdeck-web` 或调整模块划分前先与用户确认。
- 接口规则：`/api/{模块}/{动作}`，路径不含 `{id}`，参数走 query 或 body；读用 `GET`，写一律 `POST`；返回统一 `Result`/`PageResult`，业务错误走 `BizException`。
- 所有 `Long` ID 序列化为字符串（雪花 ID 19 位超出 JS 安全整数）；新建类接口返回 `Result<String>`。
- 逻辑删除：`deleted` 删除时写本行主键，唯一索引带 `deleted`；查询不得忽略逻辑删除语义。
- 枚举存字符串（`@EnumValue` 存枚举名，`@JsonValue` 输出同名），前后端共用常量映射。
- 远程执行只经 `RemoteChannel`，业务层不写 shell；Agent 只允许白名单操作类型，平台不下发任意命令。
- 事务只包写库，远程调用（SSH / Agent / 文件操作）放在事务外。
- 凭证处理只走国密与既有工具：口令传输 SM2、落库 SM4-GCM（`CryptoUtil`），密码摘要 PBKDF2-HMAC-SM3，注册码存 SM3 摘要；不在日志、接口响应中输出口令或令牌。
- 敏感配置走环境变量（`OPSDECK_*`），不把真实口令写进提交。`OPSDECK_CRYPTO_KEY` 一经用于加密不可更换。
- 权限与数据范围：业务 Service 统一经 `DataScopeService` 拿当前（部门, 环境）范围并校验，系统管理数据除外；功能权限以 `PermissionCatalog` 权限码为准。

## 数据库约束

- 表结构唯一出处：`docs/03-数据库/数据库表设计.md`；改表先改文档，再在 `docs/03-数据库/sql/upgrade/` 新增 `YYYYMMDD-序号-说明.sql` 增量脚本，不改已执行脚本，不重跑主脚本。
- 改表同步更新 `docs/03-数据库/sql/opsdeck_schema_verify.sql` 的预期值。
- 表名 `opsdeck_` 前缀，默认单数（`opsdeck_services` 是刻意例外）；不建物理外键；枚举存 `VARCHAR`。
- 已有唯一索引、逻辑删除和字段长度约定见表设计第二章，新增字段遵循同一套规则。

## 前端约束

- 新页面按 `docs/02-设计/前端开发规范.md` 模板开发：`PageContainer` + `ContentCard` + `QueryTable` / `FormDialog` / `FilterBar` / `StatusTag` / `StatCard`，路由写 `meta.title` 与 `meta.perm`。
- 禁止写死颜色、圆角、间距、字体字面量，统一用 `--od-*` token 或 Element Plus 变量；技术数据用 `.mono` / 列 `mono: true`；页面不写 `.page` padding（布局壳提供）。
- 接口按域放 `src/api/*.js`，统一走 `api/request.js`，组件内不直接调 axios；ID 一律当字符串处理。
- 状态枚举集中放 `src/constants/status.js`；按钮权限用 `v-perm` 指令。
- 新增页面完成前对照规范第六章检查清单并跑通 lint/test/build。

## 项目阶段与兼容性约定

- **项目尚未上线**：修改已有功能时不需要考虑兼容性与数据迁移，直接按最终正确设计修改，不写兼容分支、不保留旧字段/旧配置键/旧接口的过渡逻辑。
- 仍须遵守文档先行：需求、设计、表结构、模块归属的权威文档同步更新；改表按既有 SQL 流程产出脚本并同步校验脚本。

## 文档与提交约定

- 需求变更先改 PRD（01），设计和表结构跟着更新；与设计不一致的实现要在对应文档偏差章节记录，不悄悄改代码。
- 提交信息使用中文，格式如 `feat: ...` / `fix: ...` / `refactor: ...`，正文说明改了什么与为什么；不要添加 `Co-Authored-By` 等 AI 署名尾注。
- 不要擅自回退、重置或切换已有方案/分支；方案受阻先说明问题并等确认。
