# OpsDeck 代码对齐设计文档（v0.13 / 表设计 v1.3.1）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把仍按旧设计实现的三个工程（后端 `opsdeck_app` 表、拉模式 Agent、带路径变量的接口；前端旧字段与旧路径）改造成与《技术设计》v0.13、《数据库表设计》v1.3.1 完全一致，并保证三个工程各自可独立构建、可启动验证。

**Architecture:** 保持现有「三个独立工程 + 后端四模块单向依赖」的结构不变。数据库表名与列名严格按表设计 v1.3.1，Java 侧实体类名保留 `App*`（表设计第十二章明确要求），只改 `@TableName` 与属性名；Agent 从「心跳 + 长轮询」改为「常驻 HTTP 服务 + 平台直连」；所有 Controller 改为 `/api/{模块}/{动作}` 固定路径、GET 读 / POST 写。

**Tech Stack:** Java 21、Spring Boot 3.5.16、MyBatis-Plus 3.5.18、MySQL 8/9、Redis、Apache MINA SSHD、Vue 3.5 + Element Plus + Vite 5。

**Spec:**
- `docs/02-设计/微服务运维管理平台-技术设计文档.md`（v0.13）
- `docs/03-数据库/数据库表设计.md`（v1.3.1）与 `docs/03-数据库/sql/opsdeck_schema.sql`
- `docs/01-需求/微服务运维管理平台一期PRD.md`（v1.7）

## Global Constraints

- **表与字段是唯一权威**：表名、列名、索引名、枚举取值严格按 `docs/03-数据库/数据库表设计.md` v1.3.1；禁止启动时执行任何 DDL。
- **类名保留 `App*`**：`App` / `AppVersion` / `AppInstance` 等实体与 `AppService` 不改名；只把属性改成 `serviceId` / `serviceCode` / `serviceName`，并把 Controller 改名为 `ServiceController`、包改到 `web.service`（设计 5.2）。
- **接口规范**：`/api/{模块}/{动作}`，路径不含 `{id}` 或任何变量；读 `GET`、写一律 `POST`；子资源最多三段；参数小驼峰。所有 `id` / `*Id` 输出为字符串，返回单个 ID 的接口用 `Result<String>`。
- **Agent 协议**：Agent 监听 `0.0.0.0:{access_port}`（默认 9781），提供 `GET /healthz`、`GET /metrics`、`POST /exec`、`PUT /files`、`POST /token`；`/exec` 只认 12 种白名单 `type`（`FILE_DOWNLOAD` 已废弃，实现中返回不支持），未知类型 400；令牌常量时间比较，可选 `allowIps`。
- **Agent 令牌**：`opsdeck_server.agent_token` 存 SM4 密文 `v2:`（必须可还原）；注册码只存 SM3 摘要。重置令牌必须「先调 Agent `POST /token` 落盘成功、后改库」。
- **系统配置**：`opsdeck_sys_config` 预置 5 项，键与范围不可改：`metric.collect.enabled` BOOL、`metric.collect.interval.sec` INT 10~3600、`metric.raw.retain.days` INT 1~90、`metric.agg.retain.days` INT 7~3650、`server.probe.interval.sec` INT 10~600。启动全量加载到内存，读写不每次查库。
- **指标**：原始表 19 列，同时存使用率与总量/已用量；小时聚合表 19 列，总量取该小时**最后一个样本**、已用量存 avg/max、`sample_count`；采集失败写 NULL 不写 0；保留清理按批 5 万行、物理删除。
- **版本库**：`opsdeck_service_version` 唯一键 `(service_id, version_no, build_no, deleted)`；`build_no` 用 `SELECT MAX(...) FOR UPDATE` 分配且**不过滤 `deleted`**；文件路径 `{service_code}/{service_code}-{version_no}-{build_no}.jar`；MD5 相同返回 30012；同版本多份都保留、部署时按 `versionId` 明确选择。
- **服务器**：`access_port` 只有一个，含义随 `access_type`；`server_type` 只有 `APP` / `REPO`，全局最多一台 `REPO`，`REPO` 必须 SSH 且 `repo_root` 非空；`APP`→`REPO` 时同一条 UPDATE 清空 JDK 四列、`default_jdk_major`、`install_root`。
- **JDK**：服务器表内联四列 `jdk8_home`/`jdk11_home`/`jdk17_home`/`jdk21_home` + `default_jdk_major`；扫描结果不再落独立表；`{jdk}` 渲染为 JAVA_HOME。
- **`.work` 目录**：平台与实例的工作文件都在 jar 所在目录下的 `.work`；版本库本地存储为 `.work/storage`，配置 REPO 后为 `{repo_root}`，两边结构一致。
- **三个工程验证**：后端 `mvn clean package -DskipTests`、Agent `mvn package`、前端 `npm run build` 必须全部通过；任何启动的进程在验证后必须停止。

## Review Focus

1. **雪花 ID 精度**：创建/上传/部署返回的 `id` 必须是带引号的字符串；前端任何 `parseInt` / 数值比较都会导致后续接口 404。归属任务：Task 6/7/10/11。
2. **`build_no` 并发与复用**：同版本连续上传得到 `#1`/`#2` 且两个文件并存；删除 `#2` 后再传必须得到 `#3` 而不是复用 2；并发上传撞唯一键时重取一次最大值。归属任务：Task 7。
3. **Agent 令牌重置顺序**：Agent 离线或强制改库时必须拒绝并保持库值不变；在线时先把新令牌写进 Agent 的 `agent.state`，成功后才加密落库，否则之后所有调用 401。归属任务：Task 3/4。
4. **版本库落点与 REPO 约束**：没有 REPO 时落平台本机、有 REPO 时落 `repo_root`；只装 Agent 的机器不能设为 REPO；部署时能从 REPO 读回 jar 并校验 MD5；版本文件缺失时预检/部署明确失败。归属任务：Task 7/9。
5. **指标总量与 NULL**：扩容小时的总量必须取最后样本而非平均；采集失败字段写 NULL；小时重跑幂等。归属任务：Task 5。

---

### Task 0: Git 基线

**Files:** 无代码改动。

- [ ] **Step 1: 初始化仓库并确认忽略规则**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git init
git status --short | head -20
```

Expected: 不出现 `node_modules/`、`target/`、`dist/`、`.run/`、`.DS_Store`。

- [ ] **Step 2: 提交现有代码基线**

```bash
git add -A
git commit -m "chore: 导入 OpsDeck 现有代码基线（设计文档 v0.13 改造前）"
```

Expected: `git log --oneline -1` 能看到提交。

---

### Task 1: 系统配置（`opsdeck_sys_config`）

**Files:**
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfig.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfigMapper.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfigKeys.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfigRules.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfigService.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfigVO.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/system/config/SysConfigItem.java`（`record SysConfigItem(String configKey, String configValue)`）
- Modify: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/system/SystemController.java`
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/system/config/SysConfigRulesTest.java`

**Interfaces:**
- Consumes: `BaseEntity`、`StringRedisTemplate` 不需要。
- Produces:
  - `SysConfig`：`@TableName("opsdeck_sys_config")`，字段 `configKey`、`configValue`、`valueType`、`configGroup`、`description`、`editable`。
  - `SysConfigRules.validate(String key, String value): String`（返回 null 表示合法，否则返回错误消息）。
  - `SysConfigService`：`String get(String key)`、`int getInt(String key)`、`boolean getBool(String key)`、`List<SysConfigVO> list()`、`void update(List<SysConfigItem> items)`、`void reload()`。
  - `SysConfigKeys`：`METRIC_COLLECT_ENABLED`、`METRIC_COLLECT_INTERVAL_SEC`、`METRIC_RAW_RETAIN_DAYS`、`METRIC_AGG_RETAIN_DAYS`、`SERVER_PROBE_INTERVAL_SEC`。
  - `SystemController` 新增：`GET /api/system/config`、`POST /api/system/config/update`。

- [ ] **Step 1: 写失败测试**

```java
package com.tang.wcg.opsdeck.system.config;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SysConfigRulesTest {

    @Test
    void intervalRange() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC, "60"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC, "5"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC, "3601"));
    }

    @Test
    void retainRange() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "7"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "0"));
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "90"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "6"));
    }

    @Test
    void boolType() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_ENABLED, "true"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_ENABLED, "yes"));
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=SysConfigRulesTest -DfailIfNoTests=false
```

Expected: 编译失败，`SysConfigRules` 不存在。

- [ ] **Step 3: 实现实体、规则、缓存服务与接口**

要点：
- `SysConfigRules` 用 `switch (key)` 固定校验：INT 类按上表范围；BOOL 只接受 `true`/`false`；未知键拒绝。
- `SysConfigService` 用 `ConcurrentHashMap<String, SysConfig>` 缓存；`@PostConstruct` 调 `reload()`；`update` 先逐项校验、再落库、再 `reload()`；`list()` 按 `id` 升序。
- `SysConfigVO` 字段：`configKey`、`configValue`、`valueType`、`configGroup`、`description`、`editable`。
- `SystemController` 注入 `SysConfigService`，请求体用 `record ConfigUpdateRequest(List<SysConfigItem> items)`。

- [ ] **Step 4: 运行测试确认通过**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=SysConfigRulesTest -DfailIfNoTests=false
```

Expected: BUILD SUCCESS。

- [ ] **Step 5: 编译并提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend && mvn -q clean package -DskipTests
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 新增 opsdeck_sys_config 系统配置实体、缓存服务与读写接口"
```

---

### Task 2: 服务器模型与 JDK 扫描对齐

**Files:**
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerType.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerInstanceStatsProvider.java`
- Delete: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/jdk/ServerJdk.java`
- Delete: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/jdk/ServerJdkMapper.java`
- Modify: `Server.java`、`AccessType.java`（仅补 `isSsh()` 若缺）、`ServerCreateRequest.java`、`ServerUpdateRequest.java`、`ServerTestConnectionRequest.java`、`ServerPageQuery.java`、`ServerListVO.java`、`ServerDetailVO.java`、`ServerService.java`、`ServerMapper.java`（如无自定义 SQL 不改）
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/jdk/JdkScanService.java`
- Modify: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/server/ServerController.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/channel/RemoteChannelFactory.java`（`sshPort` → `accessPort`）
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/server/jdk/JdkScanMajorTest.java`

**Interfaces:**
- Consumes: Task 1 无直接依赖。
- Produces:
  - `ServerType { APP, REPO }`，`@EnumValue`/`@JsonValue` 存枚举名。
  - `Server`：`serverType`、`accessPort`、`jdk8Home`、`jdk11Home`、`jdk17Home`、`jdk21Home`、`defaultJdkMajor`、`repoRoot`；删除 `sshPort`、`agentPort`（若当前有）、`defaultJdkId`、`memTotalMb`、`diskTotalMb`、`groupName`、`tags`、`remark`。
  - `ServerService`：`Long create(ServerCreateRequest)`、`void update(Long, ServerUpdateRequest)`、`void delete(Long)`、`ServerDetailVO detail(Long)`、`PageResult<ServerListVO> page(ServerPageQuery)`、`List<ServerListVO> list()`、`void testConnection(ServerTestConnectionRequest)`、`Server getByIdOrThrow(Long)`、`Server findRepoServer()`。
  - `JdkScanService`：`ScanState scan(Long)`、`ScanState state(Long)`、`List<JdkScanService.JdkView> list(Long)`、`void setDefault(Long serverId, int major)`；`JdkView(int major, String javaHome, boolean configured, boolean isDefault)`。
  - `ServerInstanceStatsProvider`：`ServerInstanceStats stats(Long serverId)` 与 `Map<Long, ServerInstanceStats> statsOf(List<Long> serverIds)`；`ServerInstanceStats(long total, long running)`。实现放 Task 8。
  - `ServerListVO` 增加：`serverType`、`accessPort`、`defaultJdkMajor`、`repoRoot`、`instanceCount`、`runningCount`，以及 Task 5 会填充的 `cpuUsage`/`memUsage`/`memTotalMb`/`memUsedMb`/`diskUsage`/`diskTotalMb`/`diskUsedMb`。
  - `ServerDetailVO` 增加：`jdk8Home`~`jdk21Home`、`hasRepoRoot`；删除 `sshPort`、`defaultJdkId`、`memTotalMb`、`diskTotalMb`、`remark`。

- [ ] **Step 1: 写失败测试（主版本解析与路径归一）**

```java
package com.tang.wcg.opsdeck.server.jdk;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JdkScanMajorTest {

    @Test
    void majorVersions() {
        assertEquals(8, JdkScanService.majorOf("1.8.0_392"));
        assertEquals(11, JdkScanService.majorOf("11.0.20"));
        assertEquals(17, JdkScanService.majorOf("17.0.11"));
        assertEquals(21, JdkScanService.majorOf("21.0.11"));
        assertEquals(0, JdkScanService.majorOf("unknown"));
    }

    @Test
    void javaHomeStripsExecutable() {
        assertEquals("/opt/jdk17", com.tang.wcg.opsdeck.application.instance.ScriptRenderer.javaHome("/opt/jdk17/bin/java"));
        assertEquals("/opt/jdk8", com.tang.wcg.opsdeck.application.instance.ScriptRenderer.javaHome("/opt/jdk8/jre/bin/java"));
    }

    @Test
    void jdkViewShape() {
        var view = new JdkScanService.JdkView(8, "/opt/jdk8", true, true);
        assertEquals(8, view.major());
        assertTrue(view.configured());
        assertTrue(view.isDefault());
    }
}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=JdkScanMajorTest -DfailIfNoTests=false
```

Expected: 编译失败或断言失败（`majorOf` 可见性不足 / `ScriptRenderer` 尚在）。

- [ ] **Step 3: 实现服务器模型与 JDK 扫描**

要点：
- `ServerService.create`：名称唯一；`APP` 必须有 `installRoot` 且过 `PathUtil.isSafeAbsolutePath`，SSH 通道远程 `DirWriteTest` 验证可写；`REPO` 必须 `accessType.isSsh()`、`repoRoot` 合法且 `DirWriteTest(repoRoot)` 可写、全局无其他 REPO；保存后仅 APP 发 `ServerRegisteredEvent`。
- `ServerService.update`：`serverType` 可在 APP/REPO 间切换；APP→REPO 时在同一个 `Server` 更新对象里把 JDK 四列、`defaultJdkMajor`、`installRoot` 置 null（`updateById` 不能置 null，必须用 `LambdaUpdateWrapper.set(..., null)`）；REPO→APP 不清 `repoRoot`。
- `JdkScanService`：删掉 `ServerJdkMapper` 依赖与 `persist`，扫描结果先用 `ScriptRenderer.javaHome` 剥成 JAVA_HOME，再按主版本 8/11/17/21 写进 `Server` 对应列（同一主版本取第一个）；本次未扫到的主版本列置 null；若 `defaultJdkMajor` 对应列为空则清空 `defaultJdkMajor`；`list()` 从四列构造 `JdkView`。
- `ServerController`：路径改为 `/api/server/page`、`/list`、`/detail`、`/create`、`/update`、`/delete`、`/testConnection`、`/createRegisterCode`、`/resetToken`、`/scanJdk`、`/scanJdkResult`、`/jdkList`、`/setDefaultJdk`、`/metrics`；方法参数用 `@RequestParam`，不出现 `@PathVariable`。

- [ ] **Step 4: 运行测试与编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=JdkScanMajorTest -DfailIfNoTests=false
mvn -q clean package -DskipTests
```

Expected: 全部 BUILD SUCCESS。

- [ ] **Step 5: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 服务器表对齐 access_port/服务器角色/JDK 四列，JDK 扫描改为一次性探测"
```

---

### Task 3: Agent 改为常驻 HTTP 服务

**Files:**
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/AgentMain.java`
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/AgentConfig.java`
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/AgentState.java`
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/PlatformClient.java`
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/TaskRunner.java`
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/FileOps.java`
- Modify: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/MetricsCollector.java`
- Create: `opsdeck-agent/src/main/java/com/tang/wcg/opsdeck/agent/AgentHttpServer.java`
- Modify: `opsdeck-agent/build-inner.sh`（jlink 模块加 `jdk.httpserver`、`java.naming`）
- Modify: `opsdeck-agent/install-example.properties`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/resources/agent/install.sh`

**Interfaces:**
- Produces:
  - `AgentConfig`：`server()`、`code()`、`port()`（默认 9781）、`allowIps(): List<String>`（逗号分隔，空表示不限制）、`allowRoots(): List<String>`（空表示接受任意不含 `..` 的绝对路径）、`workDir()`、`stateFile()`。
  - `AgentState`：只保留 `agentId`、`token`；`update(String agentId, String token)`、`save(Path)`、`registered()`。
  - `PlatformClient`：`JsonNode register(JsonNode body)`（body 含 code、hostname、hostIp、port、osName、cpuArch、cpuCores、agentVersion）、`void announce(String token, String hostIp, int port)`；删除 `heartbeat`、`poll`、`submitResult`、`download`。
  - `AgentHttpServer`：构造 `(AgentConfig, AgentState)`，`void start() throws IOException`；路由 `/healthz`、`/metrics`、`/exec`、`/files`、`/token`。
  - `TaskRunner.execute(String type, JsonNode params): ExecResult`；`record ExecResult(int exitStatus, String stdout, String stderr)`。
  - `FileOps.writeStream(InputStream in, String path, long size): String`（返回 MD5，先写 `.part` 再原子移动）。
  - `MetricsCollector.collect(): ObjectNode` 新增字段 `memTotalMb`、`memUsedMb`、`diskTotalMb`、`diskUsedMb`。

- [ ] **Step 1: 先编译记录当前基线**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-agent && mvn -q clean package
```

Expected: 当前代码可编译（改造前基线）。

- [ ] **Step 2: 重写 Agent 主流程**

要点：
- `AgentMain.main`：加载配置/状态 → 未注册则用注册码注册（10 次重试，错误码 20011 直接退出）→ `announce` → 启动 `AgentHttpServer` → 启动 IP 变化检查线程（每 60 秒比较 `HostInfo.localIp()`，变化才 announce）。
- `AgentHttpServer`：`HttpServer.create(new InetSocketAddress("0.0.0.0", config.port()), 0)`；`/healthz` 返回 `{"version":"1.0.0","startedAt":"...","port":9781}`，不采集指标；`/metrics` 返回 `MetricsCollector.collect()`；`/exec` 解析 `{"type": "...","params": {...}}`，未知类型返回 400，异常返回 500，成功返回 `{"exitStatus":0,"stdout":"...","stderr":""}`；`/files?path=` 只接受 PUT，流式写盘并返回 `{"md5":"...","size":n}`；`/token` 接受 POST `{"token":"..."}`，更新 `AgentState` 并落盘。
- 鉴权：四个业务路由（`/healthz`、`/metrics`、`/exec`、`/files`）都要求令牌；`/token` 用旧令牌鉴权。统一从 `X-Agent-Token` 取，`MessageDigest.isEqual` 比较；`allowIps` 非空时比较 `getRemoteAddress()` 的 IP。
- 路径校验：`path` 必须是绝对路径、不含 `..`；`allowRoots` 非空时必须以其中一个为前缀。
- `TaskRunner` 删除 `FILE_DOWNLOAD` 分支；其余 11 种保持原实现；`PROC_CHECK` 继续支持 `installDir` 与 `installDirs`。
- `MetricsCollector`：`memUsage()` 改为返回 `{usage,totalMb,usedMb}`；磁盘列表取使用率最高项，写 `diskUsage`、`diskTotalMb`、`diskUsedMb`；`memTotalMb`/`memUsedMb` 一并写入；JDK 兜底同样带总量/已用。
- `install.sh`：参数增加 `--port`（默认 9781）；启动前用 `ss -lnt` 检查端口占用；先查 `$SERVER/api/agent/v1/package?arch=$PKG_ARCH` 取得 MD5，下载后用 `md5sum` 校验，不一致则退出；写 `opsdeck.agent.port=$PORT`；systemd 单元加 `KillMode=process`；下载地址改 `$SERVER/api/agent/v1/package/download?arch=$PKG_ARCH`；结束前打印防火墙放行提示。
- `build-inner.sh` jlink `--add-modules` 加入 `jdk.httpserver,java.naming`。

- [ ] **Step 3: 编译并做本地冒烟（不依赖平台注册）**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-agent && mvn -q clean package
java -jar target/agent.jar --config /tmp/nonexistent.properties
```

Expected: 因缺少 `opsdeck.agent.server` 快速失败并打印明确错误（说明配置校验生效）。随后用临时配置文件启动，另开 curl 验证 `/healthz`（无有效令牌时应 401）：

```bash
printf 'opsdeck.agent.server=http://127.0.0.1:8080\nopsdeck.agent.port=19781\nopsdeck.agent.workDir=/tmp/opsdeck-agent-smoke/.work\n' > /tmp/opsdeck-agent-smoke.properties
java -jar target/agent.jar --config /tmp/opsdeck-agent-smoke.properties &
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:19781/healthz
kill %1
```

Expected: 401（未带令牌），进程已停止。

- [ ] **Step 4: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: Agent 改为常驻 HTTP 服务，新增 healthz/metrics/exec/files/token 路由"
```

---

### Task 4: 后端 Agent 直连、探活与白名单通道

**Files:**
- Delete: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/agent/AgentTask.java`
- Delete: `AgentTaskMapper.java`、`AgentTaskView.java`、`AgentTaskResultRequest.java`、`AgentHeartbeatRequest.java`、`AgentHeartbeatResponse.java`、`MonitorProc.java`、`ProcessMonitorHook.java`、`AgentProcReport.java`
- Delete: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/instance/AgentProcessMonitor.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/agent/AgentHttpClient.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/agent/AgentHealthProbe.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/agent/AgentAnnounceRequest.java`
- Modify: `AgentService.java`、`AgentController.java`、`AgentRegisterRequest.java`、`AgentRegisterResponse.java`、`AgentAssetController.java`、`AgentAssetService.java`（下载地址改新路径、删除 `tempFile`）
- Modify: `AgentChannel.java`、`RemoteChannel.java`、`SshChannel.java`、`RemoteChannelFactory.java`
- Modify: `OpsdeckProperties.java`（Agent/Metric 配置段）
- Modify: `InstanceStatusScheduler.java`
- Modify: `ServerCollectScheduler.java`（移除 `markLostAgents`，改为 AgentHealthProbe）

**Interfaces:**
- Consumes: Task 3 的 Agent 路由与请求/响应格式。
- Produces:
  - `AgentHttpClient`：`Health healthz(String hostIp, int port, String token)`、`Health healthz(Server server)`、`JsonNode metrics(Server server)`、`ExecResult exec(Server server, String type, Map<String,Object> params, int timeoutSec)`、`String pushFile(Server server, String remotePath, InputStream in, long size)`、`void resetToken(Server server, String oldToken, String newToken)`；`record Health(boolean ok, String version, Integer port)`。
  - `AgentService`：`String createRegisterCode()`、`AgentRegisterResponse register(AgentRegisterRequest)`、`void announce(String token, AgentAnnounceRequest)`、`void resetToken(Long serverId)`、`Server authenticate(String token)`。
  - `AgentChannel` 实现新的 `RemoteChannel`（含 `metrics()`、`download()`）。
  - `RemoteChannel` 新增：`MetricSample metrics()`、`InputStream download(String remotePath)`。
  - `AgentHealthProbe`：`@Scheduled(fixedDelay = 10_000)` 固定 tick，累计到 `server.probe.interval.sec` 才真正探活一轮；连续 3 次失败按「曾在线→LOST、从未在线→OFFLINE」处理。

- [ ] **Step 1: 改接口与删除拉模式代码**

要点：
- `AgentService.register`：先消费注册码（Redis Lua 校验并删除）；生成 `agentId`、令牌；用 `hostIp`（请求上报出口 IP，缺失用 `HttpServletRequest.getRemoteAddr()` 传入）+ `port` + 令牌调 `AgentHttpClient.healthz`；不通抛 `CONNECT_FAILED` 并附「Agent 端口不可达，请检查防火墙/安全组/SELinux 是否放行端口 {port}」，不落库；通了才插入 Server（`serverType=APP`、`accessType=AGENT`、`accessPort=port`、`agentToken=CryptoUtil.encrypt(token)`、`onlineStatus=ONLINE`），发布 `ServerRegisteredEvent`。
- `AgentService` 构造器删除 `AgentTaskMapper`、`MetricService`、`ObjectProvider<ProcessMonitorHook>`、`ApplicationEventPublisher` 中不再需要的依赖（保留发布事件所需的部分）。
- `AgentService.announce`：`authenticate(token)` 后更新 `hostIp`、`accessPort`。
- `AgentService.resetToken`：生成新令牌 → `agentHttpClient.resetToken(server, oldToken, newToken)` → 成功后才 `CryptoUtil.encrypt(newToken)` 更新库；失败抛 `CONNECT_FAILED` 且不改库。
- `authenticate`：令牌格式 `agentId.secret`；用 `agentId` 查服务器；解密 `agentToken` 后常量时间比较；`sm3:` 或无法解密一律 20012。
- `AgentController` 只保留 `POST /api/agent/v1/register` 与 `/announce`；其余删除。
- `AgentAssetController` 改为 `GET /api/agent/v1/package?arch=`、`GET /api/agent/v1/package/download?arch=`；删除 `/files/{fileId}`。
- `AgentChannel`：`connect()` 调 healthz；`execute` 按 `RemoteCommand` 映射 type/params 调 `/exec`；`upload` 调 `pushFile` 并校验返回 MD5；`metrics()` 调 `AgentHttpClient.metrics` 后交给 `MetricParser.parseAgent`；`download` 抛 `UnsupportedOperationException`。
- `SshChannel`：`metrics()` 执行 `RemoteCommand.MetricSample` + `MetricParser.parse`；`download` 用 SFTP 打开远程文件流。
- `AgentHealthProbe`：按 SysConfig 间隔探活；AGENT 走 healthz，SSH 走 `channel.connect()`；成功重置 `failCount`、`onlineStatus=ONLINE`、`lastHeartbeatTime`；失败累加，3 次后 LOST/OFFLINE。
- `InstanceStatusScheduler`：删除 Agent 跳过分支，两种通道统一 `ProcCheckMulti`（AgentChannel 映射为 `PROC_CHECK` 带 `installDirs`）。
- `OpsdeckProperties.Agent`：删除 `heartbeatIntervalSec`、`lostAfterSec`、`pollHangSec`、`resultWaitSec`、`taskLeaseSec`、`taskMaxRetry`；保留 `registerCodeTtlHours`；新增 `connectTimeoutSec=3`、`fileTransferTimeoutSec=20`、`processTimeoutSec=30`、`jdkScanTimeoutSec` 复用 SSH 的值。

- [ ] **Step 2: 编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend && mvn -q clean package -DskipTests
```

Expected: BUILD SUCCESS，且全仓库 `grep -rn "AgentTask\|heartbeat(\|tasks/poll" opsdeck-backend --include='*.java'` 无结果。

- [ ] **Step 3: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: Agent 改为平台直连，删除任务表链路与心跳/长轮询，新增探活与文件推送"
```

---

### Task 5: 指标绝对值、可配置采集与小时聚合

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/metric/ServerMetric.java`
- Modify: `ServerMetricHourly.java`、`MetricSample.java`、`MetricParser.java`、`MetricService.java`、`ServerCollectScheduler.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/channel/CommandTemplates.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/metric/HourlyAggregator.java`
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/metric/MetricLatest.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerService.java`（列表填充最新指标）
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/server/metric/HourlyAggregatorTest.java`

**Interfaces:**
- Consumes: Task 1 的 `SysConfigService`；Task 4 的 `RemoteChannel.metrics()`。
- Produces:
  - `MetricSample`：
    ```java
    record MetricSample(BigDecimal cpuUsage, BigDecimal memUsage,
                        Long memTotalMb, Long memUsedMb,
                        BigDecimal diskUsage, Long diskTotalMb, Long diskUsedMb,
                        String diskDetail, BigDecimal load1m, BigDecimal load5m,
                        BigDecimal load15m, Long netInKb, Long netOutKb)
    ```
  - `MetricParser.parse(ExecResult): MetricSample`（SSH）与 `MetricParser.parseAgent(com.fasterxml.jackson.databind.JsonNode): MetricSample`（Agent `/metrics` 的 JSON）。
  - `MetricService.record(Long serverId, MetricSample sample)`；`MetricLatest latest(Long serverId)`；`Map<Long, MetricLatest> latestOf(List<Long> serverIds)`；`List<MetricPoint> series(Long, String)`；`void aggregateHour(LocalDateTime)`；`void cleanup()`。
  - `HourlyAggregator.aggregate(Long serverId, LocalDateTime statHour, List<MetricSample> samples): ServerMetricHourly`（无样本返回 null；总量取最后非空样本；`*_avg`/`*_max` 对已用量；`sampleCount`）。
  - `MetricPoint(LocalDateTime time, BigDecimal cpu, BigDecimal mem, BigDecimal disk, Long memTotalMb, Long memUsedMb, Long diskTotalMb, Long diskUsedMb)`。

- [ ] **Step 1: 写失败测试（总量取最后样本）**

```java
package com.tang.wcg.opsdeck.server.metric;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class HourlyAggregatorTest {

    private static MetricSample sample(long memTotal, long memUsed, String cpu, String disk) {
        return new MetricSample(new BigDecimal(cpu), new BigDecimal("40"), memTotal, memUsed,
                new BigDecimal(disk), 1000L, 500L, "[]", null, null, null, null, null);
    }

    @Test
    void totalsUseLastSample() {
        var hour = LocalDateTime.of(2026, 12, 4, 15, 0);
        var rows = List.of(sample(8192, 4096, "10", "20"), sample(16384, 8192, "30", "40"));
        ServerMetricHourly h = HourlyAggregator.aggregate(1L, hour, rows);
        assertNotNull(h);
        assertEquals(16384L, h.getMemTotalMb());
        assertEquals(0, new BigDecimal("6144.00").compareTo(h.getMemUsedAvg()));
        assertEquals(0, new BigDecimal("8192").compareTo(new BigDecimal(h.getMemUsedMax().toPlainString())));
        assertEquals(2, h.getSampleCount());
    }

    @Test
    void emptySamplesReturnNull() {
        assertNull(HourlyAggregator.aggregate(1L, LocalDateTime.now(), List.of()));
    }
}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=HourlyAggregatorTest -DfailIfNoTests=false
```

Expected: 编译失败（`MetricSample` 字段/`HourlyAggregator` 不存在）。

- [ ] **Step 3: 实现指标链路**

要点：
- `ServerMetric` 加 `memTotalMb`、`memUsedMb`、`diskTotalMb`、`diskUsedMb`；`ServerMetricHourly` 加 `memTotalMb`、`memUsedAvg`、`memUsedMax`、`diskTotalMb`、`diskUsedAvg`、`diskUsedMax`；已用量字段用 `BigDecimal`。
- `MetricParser`：`free -m` 行解析总量/已用并返回 `MetricSample` 的绝对值；磁盘取使用率最高项的 `totalMb`/`usedMb`；JSON 明细保留。
- `CommandTemplates.metricSample` 输出保持现有分区，确保 `free` 行与 `df` 行带总量/已用。
- `MetricService.record` 写全字段；同时把 `MetricLatest` JSON 写 Redis `opsdeck:metric:latest:{serverId}`，TTL 10 分钟。
- `aggregateHour`：用 `HourlyAggregator`；按 `(serverId, statHour)` 先查后更新，保证重跑幂等。
- `cleanup`：从 `SysConfigService` 读 `metric.raw.retain.days` / `metric.agg.retain.days`；每批 `DELETE ... LIMIT 50000` 循环（MyBatis-Plus `delete` 带 `last("LIMIT 50000")` 不被允许时改用自定义 Mapper SQL）；物理删除。
- `ServerCollectScheduler`：固定 10 秒 tick，累计到配置间隔才执行一轮；`metric.collect.enabled=false` 时跳过；只采集 `onlineStatus=ONLINE` 的服务器（SSH + Agent），通过 `RemoteChannel.metrics()`；采集失败只记日志、不改在线状态（在线状态由 Task 4 的 `AgentHealthProbe` 统一维护）；不再有 Agent 心跳路径；小时聚合 `@Scheduled(cron = "0 5 * * * ?")`；清理 `02:10` / `02:20` 两个任务。
- `ServerService.page` 用 `MetricService.latestOf` 填充列表指标；`ServerInstanceStatsProvider` 填充实例数（Task 8 的实现未就绪时用 `ObjectProvider` 容忍缺失）。

- [ ] **Step 4: 运行测试与编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=HourlyAggregatorTest -DfailIfNoTests=false
mvn -q clean package -DskipTests
```

Expected: BUILD SUCCESS。

- [ ] **Step 5: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 指标补充总量/已用量，采集间隔与保留期改由系统配置驱动"
```

---

### Task 6: 服务定义改名与接口（`opsdeck_services`）

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/app/App.java`、`AppCreateRequest.java`、`AppUpdateRequest.java`、`AppQuery.java`、`AppVO.java`、`AppService.java`
- Rename/Move: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/app/AppController.java` → `.../web/service/ServiceController.java`（类名 `ServiceController`）
- Rename/Move: `.../web/release/ReleaseController.java` → `.../web/service/ReleaseController.java`
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/release/ReleaseRecordService.java`（增加分页查询）
- Modify: `AppErrorCode.java`（30012 消息、30001 文案）
- Modify: `application/app/` 包内及所有引用 `App::getAppCode/getAppName/setAppCode/setAppName` 的文件（`AppService`、`InstanceService`、`InstanceLayout`、`DeployService` 等，本任务只改「服务定义」自身；`AppVersion`/`AppInstance` 的 `appId` 留到 Task 7/8）

**Interfaces:**
- Produces:
  - `App`：`@TableName("opsdeck_services")`；字段 `serviceCode`、`serviceName`、`defaultPort`、`startCmdTemplate`、`defaultJvmArgs`、`defaultProgArgs`、`envJson`；删除 `description`、`groupName`、`tags`。
  - `AppCreateRequest(String serviceCode, String serviceName, Integer defaultPort, String startCmdTemplate, String defaultJvmArgs, String defaultProgArgs, String envJson)`。
  - `AppUpdateRequest(String serviceName, Integer defaultPort, ...同上)`。
  - `AppVO`：`serviceCode`、`serviceName`、`serviceId`、计数字段等。
  - `ServiceController`：`GET /api/service/page|list|detail`、`POST /api/service/create|update|delete`。
  - `ReleaseController`：`GET /api/service/release/page?serviceId=&pageNum=&pageSize=`；`ReleaseRecordService.page(Long serviceId, int pageNum, int pageSize): PageResult<ReleaseRecord>`。

- [ ] **Step 1: 机械改名并改表映射**

要点：
- `App` 的 `@TableName("opsdeck_services")`；`service_code`/`service_name` 属性。
- 服务定义侧 `App.appCode` → `serviceCode`、`App.appName` → `serviceName`；`AppVO` 同步；`AppQuery` 改为 `serviceCode`、`serviceName`、`keyword`。`AppVersion`/`AppInstance` 的 `appId` 本任务不动。
- `AppService`：删除描述/分组/标签的读写；`create/update` 只处理四项；`page` 支持 `serviceCode`/`serviceName` 过滤；`toVO` 计数改用 `serviceId`。
- `AppErrorCode.VERSION_DUPLICATED` 消息改为 `文件未变化，已存在为 {版本号}#{小版本号}`（占位符由调用方传入）。
- `ServiceController` 方法签名：`create(@Valid @RequestBody AppCreateRequest)`、`update(@RequestParam Long id, ...)`、`delete(@RequestParam Long id)`、`page(AppQuery)`、`detail(@RequestParam Long id)`；返回 `Result<String>` 的接口保持字符串 ID。
- `ReleaseController` 用 `@RequestParam Long serviceId` + 分页参数。

- [ ] **Step 2: 编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend && mvn -q clean package -DskipTests
```

Expected: BUILD SUCCESS；`grep -rn "@TableName(\"opsdeck_app\")" opsdeck-backend` 无结果。

- [ ] **Step 3: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "refactor: 服务定义表与字段统一为 service_*，接口迁到 /api/service"
```

---

### Task 7: 版本库 `build_no`、落盘规则与清理文件

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/version/AppVersion.java`、`AppVersionMapper.java`、`AppVersionService.java`、`AppVersionVO.java`（VO 增加 `buildNo`、`displayVersion`、`storageServerId`）
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/app/AppService.java`（版本计数改用 `AppVersion::getServiceId`）
- Create: `opsdeck-backend/opsdeck-module-app/.../application/version/VersionFileName.java`
- Create: `opsdeck-backend/opsdeck-module-app/.../application/version/VersionStorage.java`
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/version` 相关的控制器（`VersionController` 移到 `web.service`）
- Modify: `opsdeck-backend/opsdeck-common/.../work/WorkDirs.java`（删除 `appsDir`，存储根改用 `storageDir`）
- Modify: `RemoteCommand.java`、`CommandTemplates.java`、`AgentChannel.java`（新增 SSH 专用 `DeleteFile`）
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/application/version/VersionFileNameTest.java`

**Interfaces:**
- Consumes: Task 2 的 `ServerService`/`ServerMapper`（找 REPO）、`RemoteChannelFactory`、Task 6 的 `App.getServiceCode()`。
- Produces:
  - `AppVersion`：`@TableName("opsdeck_service_version")`；字段 `serviceId`、`versionNo`、`buildNo`、`fileName`、`filePath`、`storageServerId`、`fileSize`、`fileMd5`、`changeNote`、`enabled`、`uploadTime`。
  - `AppVersionMapper.selectMaxBuildNoForUpdate(Long serviceId, String versionNo): Integer`（自定义 SQL，不过滤 `deleted`）。
  - `VersionFileName.relPath(String serviceCode, String versionNo, int buildNo): String`；`validateVersionNo(String)`。
  - `VersionStorage`：`StoredFile store(MultipartFile file, App app, int buildNo)`、`InputStream open(AppVersion version)`、`boolean exists(AppVersion version)`、`void deleteFile(AppVersion version)`、`boolean repoConfigured()`；`record StoredFile(String relPath, Long storageServerId, long size, String md5)`。
  - `AppVersionService`：`Long upload(Long serviceId, MultipartFile file, String versionNo, String changeNote)`（MD5 重复时抛 30012）；`List<AppVersionVO> list(Long serviceId)`；`void setEnabled(Long serviceId, Long versionId, boolean enabled)`；`void delete(Long serviceId, Long versionId)`；`void cleanFile(Long serviceId, Long versionId)`；`void download(Long serviceId, Long versionId, OutputStream out)`。
  - `VersionController`：`POST /api/service/version/upload`、`GET /api/service/version/page`、`POST /api/service/version/setEnabled`、`POST /api/service/version/delete`、`POST /api/service/version/cleanFile`、`GET /api/service/version/download`。

- [ ] **Step 1: 写失败测试（文件名与安全校验）**

```java
package com.tang.wcg.opsdeck.application.version;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VersionFileNameTest {

    @Test
    void pathRule() {
        assertEquals("order/order-1.2.0-2.jar", VersionFileName.relPath("order", "1.2.0", 2));
    }

    @Test
    void rejectsUnsafeSegments() {
        assertThrows(IllegalArgumentException.class, () -> VersionFileName.relPath("../x", "1.0.0", 1));
        assertThrows(IllegalArgumentException.class, () -> VersionFileName.relPath("order", "../1.0", 1));
    }
}
```

- [ ] **Step 2: 运行确认失败**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=VersionFileNameTest -DfailIfNoTests=false
```

Expected: 编译失败（`VersionFileName` 不存在）。

- [ ] **Step 3: 实现上传/落盘/下载/清理**

要点：
- 上传顺序：读 `MultipartFile.getInputStream()` 计算 MD5（文件已落本地临时盘，可重复读）→ 查该服务下相同 `fileMd5` 且 `deleted=0` 的版本；命中则抛 30012（消息带已有 `versionNo#buildNo`）→ 事务内 `selectMaxBuildNoForUpdate` 分配 `buildNo`，冲突重取一次 → `VersionStorage.store`（本地或 REPO）→ 插入 DB（`storageServerId` 记录落点）。
- `VersionStorage.store`：
  - 无 REPO：写 `{storageDir}/.tmp/{uuid}.part`（边写边算 MD5），`Files.move` 到 `{storageDir}/{relPath}`；目标已存在先改名 `.orphan-{timestamp}`。
  - 有 REPO：必须是 SSH；先 `DirWriteTest(repoRoot + "/.tmp")` 确保中转目录可写；`channel.upload` 流式写到 `{repoRoot}/.tmp/{uuid}.part`，`RemoteCommand.MoveFile` 到 `{repoRoot}/{relPath}`；目标已存在先 `MoveFile` 到 `.orphan-{timestamp}`（命令失败视为不存在）；返回 `storageServerId`。
  - 不信任客户端文件名，`fileName` 只存展示用原名。
- `AppVersionService.delete` 只逻辑删记录，不删文件；`cleanFile`：拒绝被实例引用（查 `AppInstance.versionId`），要求 `enabled=0`，然后 `VersionStorage.deleteFile`。
- `VersionStorage.open`：本地读 `storageDir/{filePath}`；REPO 用 `RemoteChannelFactory.open(repoServer).download(path)`。
- `VersionStorage.deleteFile`：本地 `Files.deleteIfExists`；REPO 用 `RemoteCommand.DeleteFile`（SSH 通道 `rm -f` 白名单命令；AgentChannel 抛不支持，REPO 不允许 Agent 所以不会走到）。
- `WorkDirs` 删除 `appsDir`，新增 `storageDir` 直接作为存储根。
- `VersionController.download` 用 `StreamingResponseBody` 写 `versionService.download`；`upload` 返回 `Result<String>`（versionId）。

- [ ] **Step 4: 运行测试与编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend
mvn -q -pl opsdeck-web -am test -Dtest=VersionFileNameTest -DfailIfNoTests=false
mvn -q clean package -DskipTests
```

Expected: BUILD SUCCESS。

- [ ] **Step 5: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 版本库支持 build_no 多次上传、按服务编码落盘与显式清理文件"
```

---

### Task 8: 实例、JDK 解析、状态巡检与服务端统计

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/instance/AppInstance.java`、`AppInstanceVO.java`、`InstanceQuery.java`、`InstanceConfigRequest.java`、`InstanceAdoptRequest.java`、`InstanceService.java`、`InstanceOperator.java`、`JdkResolver.java`、`InstanceStatusScheduler.java`、`AppInstanceMapper.java`（如无自定义 SQL 不改）
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/app/AppService.java`（实例计数改用 `AppInstance::getServiceId`）
- Create: `opsdeck-backend/opsdeck-module-app/.../application/instance/InstanceServerStatsProvider.java`（实现 `ServerInstanceStatsProvider`）
- Modify: `opsdeck-backend/opsdeck-web/.../web/instance/InstanceController.java`、`ServerInstanceController.java`

**Interfaces:**
- Consumes: Task 2 的 `Server` JDK 四列、Task 6 的 `serviceId`、Task 4 的 `RemoteChannel`。
- Produces:
  - `AppInstance`：`@TableName("opsdeck_service_instance")`；`serviceId`。
  - `AppInstanceVO`：`serviceId`、`serviceCode`、`serviceName`、`versionNo`（展示含 `#buildNo`）。
  - `InstanceQuery`：`serviceId`。
  - `JdkResolver.resolve(Server server, String preferredJdkHome): String`：返回 JAVA_HOME；优先指定值（必须是该服务器四列之一，传入 `.../bin/java` 时先剥成 JAVA_HOME），否则用 `defaultJdkMajor` 对应列；都没有抛 30023。
  - `InstanceServerStatsProvider implements ServerInstanceStatsProvider`。
  - `InstanceController`：`GET /api/instance/page|list|detail|log|logDownload|rollbackTargets`、`POST /api/instance/updateConfig|start|stop|restart|batchStartStop|rollback|adopt`。
  - `ServerInstanceController`：`GET /api/server/instanceList?serverId=`（类仍放 `web.instance`）。

- [ ] **Step 1: 机械改名并实现 JDK 解析与统计**

要点：
- 全模块 `appId` → `serviceId`，`listByApp` → `listByService`。
- `JdkResolver` 不再依赖 `ServerJdkMapper`；只查 `Server` 的四列。
- `InstanceStatusScheduler` 两种通道都巡检：`ProcCheckMulti` 一次带该服务器所有安装目录；AgentChannel 转 `PROC_CHECK`。
- `InstanceServerStatsProvider` 批量统计 `total/running`，供服务器列表使用。
- `AppInstance.jdkPath` 存 JAVA_HOME；`ScriptRenderer.javaHome` 继续兼容可执行文件路径。
- 控制器全部改固定路径，参数走 query/body；批量接口名 `batchStartStop`；回滚目标用 `GET /api/instance/rollbackTargets?instanceId=`。

- [ ] **Step 2: 编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend && mvn -q clean package -DskipTests
```

Expected: BUILD SUCCESS；`grep -rn "ServerJdk" opsdeck-backend --include='*.java'` 无结果。

- [ ] **Step 3: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "refactor: 实例表与字段对齐 service_id，JDK 解析改为服务器四列，状态巡检覆盖 Agent"
```

---

### Task 9: 部署、发布记录与看板

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/deploy/DeployTask.java`、`DeployItem.java`、`DeployCreateRequest.java`、`DeployItemRequest.java`、`DeployPrecheckRequest.java`、`DeployQuery.java`、`DeployTaskVO.java`、`DeployService.java`、`DeployWorker.java`、`DeployLockService.java`、`DeployPrecheckResult.java`
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/release/ReleaseRecord.java`、`ReleaseRecordService.java`
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/dashboard/DashboardService.java`
- Modify: `opsdeck-backend/opsdeck-module-app/.../application/instance/InstanceLayout.java`
- Modify: `opsdeck-backend/opsdeck-web/.../web/deploy/DeployController.java`、`.../web/dashboard/DashboardController.java`

**Interfaces:**
- Consumes: Task 6 的 `serviceId`/`serviceCode`、Task 7 的 `VersionStorage.open`、Task 8 的 `JdkResolver`。
- Produces:
  - `DeployTask`/`DeployItem`/`ReleaseRecord`：`serviceId`。
  - `DeployCreateRequest(Long serviceId, Long versionId, List<DeployItemRequest> items)`；`DeployItemRequest` 的 `jdkPath` 语义为 JAVA_HOME。
  - `DeployService.precheck`：校验服务器 `serverType=APP` 且 `onlineStatus=ONLINE`、`installRoot` 非空、JDK 可用、端口空闲、磁盘够用、版本文件存在、同版本同端口无进行中任务。
  - `DeployWorker` 用 `VersionStorage.open(version)` 读 jar，再通过目标 `RemoteChannel.upload` 推送到 `.work/tmp`，校验 MD5 后移动。
  - `DeployController`：`POST /api/deploy/precheck|create|retry`、`GET /api/deploy/page|detail`。
  - `DashboardSummary` 字段 `appTotal` → `serviceTotal`。

- [ ] **Step 1: 改部署链路**

要点：
- `InstanceLayout.installDir(server, app, port)` 改用 `app.getServiceCode()`。
- `DeployService.create/rollback/retry/page/detail` 全部改 `serviceId`。
- `DeployLockService` 锁键改为 `opsdeck:deploy:lock:{serviceId}:{versionId}:{serverId}:{port}`。
- `checkDeployable`：`serverType != APP` 或 `installRoot` 为空 → 拒绝；在线状态对 SSH/Agent 都检查。
- 预检增加版本文件存在性检查（`VersionStorage.exists`）。
- `DeployWorker` 注入 `VersionStorage`，替换 `Files.newInputStream(versionService.jarPath(...))`。
- `DeployTaskVO` 增加 `serviceId/serviceCode/serviceName`，版本展示串含 `#buildNo`。
- `DashboardService` 查询与返回字段改 `serviceTotal`。
- `DeployController` 固定路径，参数用 query/body。

- [ ] **Step 2: 编译**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend && mvn -q clean package -DskipTests
```

Expected: BUILD SUCCESS；`grep -rn "getAppId()\|setAppId(" opsdeck-backend --include='*.java'` 无结果。

- [ ] **Step 3: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "refactor: 部署/发布/看板对齐 service_id，部署改为从版本库存储读 jar"
```

---

### Task 10: 接口与配置收口

**Files:**
- Modify: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/...`（所有 Controller 检查）
- Modify: `opsdeck-backend/opsdeck-common/.../web/TraceIdFilter.java`
- Modify: `opsdeck-backend/opsdeck-web/src/main/resources/application.yml`
- Modify: `opsdeck-backend/opsdeck-common/.../config/OpsdeckProperties.java`（若 Task 4 未完全清理）
- Modify: `opsdeck-backend/opsdeck-common/.../work/WorkDirs.java`（注释与目录说明）

**Interfaces:** 无新增，只做收口。

- [ ] **Step 1: 全量检索旧接口与旧配置**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
grep -rn "@PathVariable\|@PutMapping\|@DeleteMapping" opsdeck-backend/opsdeck-web/src/main/java || true
grep -rn "/api/apps\|/api/servers\|/api/instances\|/api/deploys\|test-connection\|register-code\|jdk/scan\|reset-token" opsdeck-backend/opsdeck-web/src/main/java || true
```

Expected: 两条命令均无输出（前端旧路径在 Task 11 一并处理）。

- [ ] **Step 2: 统一访问日志与配置**

要点：
- `TraceIdFilter` 日志改为 `log.info("[API] {} {} {}ms code={}", method, uri, cost, response.getStatus())`；业务 code 不可得时以 HTTP 状态记录（注释说明）。
- `application.yml` 删除 `opsdeck.metric.collect-interval-sec`、`retain-days`、`aggregate-retain-days` 与 `opsdeck.agent.heartbeat-interval-sec`、`lost-after-sec`、`poll-hang-sec`、`result-wait-sec`；保留 `opsdeck.metric.warn-percent`；新增 `opsdeck.agent.connect-timeout-sec: 3`、`file-transfer-timeout-sec: 20`、`process-timeout-sec: 30`。
- `OpsdeckProperties.Metric` 只保留 `warnPercent`；`OpsdeckProperties.Agent` 与 Task 4 的新字段一致，不留旧心跳字段。
- `WorkDirs` 注释与字段改为 `storage/{service_code}/{service_code}-{version}-{build}.jar`；删除 `apps` 目录。

- [ ] **Step 3: 编译并提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend && mvn -q clean package -DskipTests
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "chore: 接口路径/访问日志/运行配置收口"
```

---

### Task 11: 前端 API 层与常量

**Files:**
- Delete: `opsdeck-ui/src/api/app.js`
- Create: `opsdeck-ui/src/api/service.js`、`opsdeck-ui/src/api/version.js`
- Modify: `opsdeck-ui/src/api/server.js`、`instance.js`、`deploy.js`、`dashboard.js`、`system.js`
- Modify: `opsdeck-ui/src/constants/status.js`
- Modify: `opsdeck-ui/src/views/**` 的 import 语句（只改 import，不改字段）

**Interfaces:**
- `service.js`：`pageServices`、`listServices`、`getService`、`createService`、`updateService`、`removeService`、`listReleases`。
- `version.js`：`listVersions`、`uploadVersion`、`setVersionEnabled`、`removeVersion`、`cleanVersionFile`、`versionDownloadUrl`。
- `instance.js`：`pageInstances`、`listInstances(serviceId|serverId)`、`getInstance`、`updateInstanceConfig`、`startInstance`、`stopInstance`、`restartInstance`、`batchInstance`、`adoptInstance`、`getInstanceLog`、`instanceLogDownloadUrl`、`listRollbackTargets`、`rollbackInstance`。
- `server.js`：`pageServers`、`listServers`、`getServer`、`createServer`、`updateServer`、`removeServer`、`testConnection`、`listJdks`、`scanJdks`、`scanJdksState`、`setDefaultJdk`、`getServerMetrics`、`createRegisterCode`、`resetAgentToken`。
- `system.js`：新增 `getConfig`、`updateConfig`。

- [ ] **Step 1: 重写 API 模块**

要点（固定路径，参数不进路径）：
- server：`/server/page`、`/server/list`、`/server/detail?id=`、`/server/create`、`/server/update`、`/server/delete`、`/server/testConnection`、`/server/createRegisterCode`、`/server/scanJdk`、`/server/scanJdkResult`、`/server/jdkList`、`/server/setDefaultJdk`、`/server/metrics`、`/server/resetToken`、`/server/instanceList`。
- service：`/service/page|list|detail|create|update|delete`、`/service/release/page`。
- version：`/service/version/upload|page|setEnabled|delete|cleanFile|download`。
- instance：`/instance/page|list|detail|updateConfig|log|logDownload|start|stop|restart|batchStartStop|rollback|rollbackTargets|adopt`。
- deploy：`/deploy/precheck|create|page|detail|retry`。
- 所有写操作 `POST`；下载返回 URL 的用 `GET ...?id=`；前端不再拼 `/{id}`。
- `constants/status.js` 增加 `SERVER_TYPE`（APP 服务运行 / REPO 版本库）；`ACCESS_TYPE`、`INSTANCE_STATUS`、`TASK_STATUS` 保持。

- [ ] **Step 2: 构建**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-ui && npm run build
```

Expected: 构建成功（视图字段尚未改不影响编译）。

- [ ] **Step 3: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "refactor: 前端接口层改为固定路径，拆出 service.js/version.js"
```

---

### Task 12: 前端服务器页面

**Files:**
- Modify: `opsdeck-ui/src/views/server/ServerListView.vue`
- Modify: `opsdeck-ui/src/views/server/ServerFormDialog.vue`
- Modify: `opsdeck-ui/src/views/server/ServerDetailView.vue`
- Create: `opsdeck-ui/src/views/server/AgentRegisterDialog.vue`
- Modify: `opsdeck-ui/src/components/StatusTag.vue`（如需）
- Modify: `opsdeck-ui/src/constants/status.js`（补齐映射）

**Interfaces:** 依赖 Task 11 的 API。

- [ ] **Step 1: 服务器列表与表单**

要点：
- 列表按 `serverType` 分两个 tab：「服务运行」「版本库」，版本库 tab 已有记录时新增置灰。
- 工具栏三个入口：「新增服务器」（SSH 表单）、「新增 Agent」（打开 `AgentRegisterDialog`：生成注册码并展示带 `--port 9781` 的安装命令）、「新增版本库」（REPO 表单，已有 REPO 时置灰）。
- 列：名称、类型、IP、接入方式、接入端口、状态、CPU/内存/磁盘（百分比 + 已用/总量）、默认 JDK、实例数；REPO 行改显示 `repoRoot` 与剩余空间（无数据时「未采集」）。
- 表单：先选 `serverType`；APP 显示 `accessType`（SSH_PASSWORD/SSH_KEY）、`accessPort`（标签「SSH 端口」，默认 22）、SSH 用户/凭证、`installRoot`（默认 `/data/services`）；REPO 显示 `repoRoot`（默认 `/data/opsdeck-repo`）且必须配 SSH 凭证，不显示 JDK/安装目录。
- `accessPort` 只有一个输入框；切换 `accessType` 时重置默认值并提示。
- 删除 `groupName`/`tags`/`remark` 字段。

- [ ] **Step 2: 服务器详情**

要点：
- 概览字段改为 `accessPort`、`serverType`、`repoRoot`（REPO）、JDK 四列（APP）。
- JDK tab：调用 `jdkList` 展示 8/11/17/21 四行（路径、是否配置、是否默认）；`setDefaultJdk` 传 `defaultJdkMajor`；扫描状态用 `scanJdkResult`。
- 指标 tab：KPI 显示 `已用 / 总量`（如 `4.0 GB / 8.0 GB`），曲线继续用百分比；说明文案改为「平台按系统配置间隔主动采集」。
- Agent tab：安装命令带 `--port 9781`，提示平台需能访问该端口；不显示 Agent 上报的总量字段。
- REPO 类型隐藏实例/JDK tab，保留概览与指标。

- [ ] **Step 3: 构建并提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-ui && npm run build
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 前端服务器页对齐服务器角色、单端口、JDK 四列与指标绝对值"
```

---

### Task 13: 前端服务/版本/实例/部署页面

**Files:**
- Modify: `opsdeck-ui/src/views/app/AppCenterView.vue`、`AppListView.vue`、`AppDetailView.vue`、`AppFormDialog.vue`
- Modify: `opsdeck-ui/src/views/instance/InstanceTable.vue`、`InstanceListView.vue`
- Create: `opsdeck-ui/src/views/instance/InstanceDetailView.vue`
- Create: `opsdeck-ui/src/views/deploy/DeployCreateView.vue`（承载 `DeployCreateDialog`，对应 `/apps/:id/deploy?versionId=`）
- Modify: `opsdeck-ui/src/router/index.js`（新增 `/instances/:id`、`/apps/:id/deploy` 与 `/settings`，见 Task 14）
- Modify: `opsdeck-ui/src/views/deploy/DeployCreateDialog.vue`、`DeployListView.vue`、`DeployDetailView.vue`
- Modify: `opsdeck-ui/src/views/dashboard/DashboardView.vue`

**Interfaces:** 依赖 Task 11 的 API 与 Task 12 的字段约定。

- [ ] **Step 1: 服务与版本**

要点：
- 字段全部改 `serviceCode`/`serviceName`/`serviceId`；删除描述/分组/标签的展示、表单、筛选。
- 版本列表按 `versionNo` 分组、组内 `buildNo` 倒序显示 `1.2.0#2`；最新一份默认勾选；上传对话框只有版本号 + jar + 变更说明，不再有 build 输入。
- 版本操作：启用/禁用、删除记录、清理文件（调用 `cleanFile`，失败时展示后端原因）、下载。
- 部署入口使用 `versionId` 明确选择某一份；不隐式取最新。

- [ ] **Step 2: 实例与部署**

要点：
- 实例表字段 `serviceName`/`serviceCode`；新增实例详情页 `/instances/:id`，展示状态、进程信息、启动配置、日志、版本历史，并提供启动/停止/重启/回滚/编辑配置入口。
- 实例详情/配置 JDK 改为服务器四列下拉（`jdkList`），值为 JAVA_HOME。
- 部署弹窗：服务器列表只选 `serverType=APP`、在线、`installRoot` 已配置；每台服务器显示默认 JDK 与磁盘剩余；版本显示 `1.2.0#2`；预检结果逐项展示；提交用 `serviceId`/`versionId`。
- 服务详情的「新建部署」按钮改为路由 `/apps/:id/deploy?versionId=`，由 `DeployCreateView` 承载弹窗；创建成功后跳转 `/deploy-tasks/:id`。
- 部署列表/详情字段 `serviceName`/`serviceCode`，版本显示含 build。
- 看板字段 `serviceTotal`。

- [ ] **Step 3: 构建并提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-ui && npm run build
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 前端服务/版本/实例/部署页对齐服务命名、build_no 与部署目标约束"
```

---

### Task 14: 系统设置页

**Files:**
- Create: `opsdeck-ui/src/views/system/SystemSettingsView.vue`
- Modify: `opsdeck-ui/src/router/index.js`
- Modify: `opsdeck-ui/src/layouts/MainLayout.vue`

**Interfaces:**
- Consumes: Task 11 的 `getConfig`、`updateConfig`。

- [ ] **Step 1: 实现页面与入口**

要点：
- 路由 `/settings`，标题「系统设置」；左侧一级菜单保持四项，不新增第五项，在页头右侧放齿轮图标进入。
- 表单展示 5 项：采集开关（switch）、采集间隔（10~3600）、原始值保留天（1~90）、聚合值保留天（7~3650）、探活间隔（10~600）；显示说明文字。
- 保存调用 `updateConfig(items)`；成功提示「已保存，热生效」；「恢复默认」只把表单填回默认值，仍需用户点保存。
- 若后端返回范围错误，按统一拦截器弹错，不关闭页面。

- [ ] **Step 2: 构建并提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-ui && npm run build
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "feat: 新增系统设置页，支持采集间隔与保留天数热配置"
```

---

### Task 15: 数据库升级、端到端验证与文档同步

**Files:**
- Modify: `docs/02-设计/微服务运维管理平台-技术设计文档.md`（8.4 补 `cleanFile`；变更记录 v0.14）
- Modify: `docs/03-数据库/数据库表设计.md`（如 `cleanFile` 语义需补说明；变更记录 v1.3.2）
- Modify: `README.md`、`opsdeck-backend/README.md`、`opsdeck-agent/README.md`、`opsdeck-ui/README.md`（类/包/接口/Agent 端口配置的最终状态）
- 无代码新增。

**Prerequisites:** 执行前用户提供 `OPSDECK_DB_USER` / `OPSDECK_DB_PASSWORD`（远程库 `192.168.5.200:18306`）以及 `OPSDECK_REDIS_HOST` / `OPSDECK_REDIS_PORT` / `OPSDECK_REDIS_PASSWORD`。凭证只写进 `/tmp/opsdeck-verify.env`（权限 600），不写进仓库；每个 shell 步骤先 source 它。

```bash
cat > /tmp/opsdeck-verify.env <<'EOF'
OPSDECK_DB_HOST=192.168.5.200
OPSDECK_DB_PORT=18306
OPSDECK_DB_USER=<填写>
OPSDECK_DB_PASSWORD=<填写>
OPSDECK_REDIS_HOST=<填写>
OPSDECK_REDIS_PORT=<填写>
OPSDECK_REDIS_PASSWORD=<填写>
EOF
chmod 600 /tmp/opsdeck-verify.env
```

- [ ] **Step 1: 备份并执行增量脚本**

```bash
. /tmp/opsdeck-verify.env
cd /Users/txran/Documents/LearningSpace/opsdeck
mysqldump -h"$OPSDECK_DB_HOST" -P"$OPSDECK_DB_PORT" -u"$OPSDECK_DB_USER" -p"$OPSDECK_DB_PASSWORD" \
  --single-transaction opsdeck > /tmp/opsdeck-pre-v1.3.1.sql
# 先判定当前结构：有 server_type 说明已是 v1.2.0，直接跑 20261204 系列；
# 没有 server_type 说明仍停在 v1.1.x，先补跑 20261203-01~03。
# 若 opsdeck_server 已有 access_port，说明已是 v1.3.1，跳过 20261203 系列（否则会加回 agent_port）。
HAS_TYPE=$(mysql -N -h"$OPSDECK_DB_HOST" -P"$OPSDECK_DB_PORT" -u"$OPSDECK_DB_USER" -p"$OPSDECK_DB_PASSWORD" \
  -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='opsdeck' AND table_name='opsdeck_server' AND column_name='server_type'")
if [ "$HAS_TYPE" = "0" ]; then
  for f in docs/03-数据库/sql/upgrade/20261203-*.sql; do
    mysql -h"$OPSDECK_DB_HOST" -P"$OPSDECK_DB_PORT" -u"$OPSDECK_DB_USER" -p"$OPSDECK_DB_PASSWORD" opsdeck < "$f"
  done
fi
for f in docs/03-数据库/sql/upgrade/20261204-*.sql; do
  mysql -h"$OPSDECK_DB_HOST" -P"$OPSDECK_DB_PORT" -u"$OPSDECK_DB_USER" -p"$OPSDECK_DB_PASSWORD" opsdeck < "$f"
done
mysql -h"$OPSDECK_DB_HOST" -P"$OPSDECK_DB_PORT" -u"$OPSDECK_DB_USER" -p"$OPSDECK_DB_PASSWORD" opsdeck \
  < docs/03-数据库/sql/opsdeck_schema_verify.sql
```

注意：20261203 系列的目标是 v1.1.x → v1.2.0；若库已是 v1.2.0（有 ssh_port + agent_port、无 access_port），重复执行是幂等的（会 `DO 0` 跳过或按目标结构补列）。若库已经是 v1.3.1（有 access_port），不要执行 20261203 系列（会把 agent_port 加回来），只跑 20261204 系列。

Expected: 5 个脚本无报错；verify 10 张表全部 OK。若库已是 v1.3.1，脚本幂等跳过。

- [ ] **Step 2: 启动平台并冒烟**

```bash
. /tmp/opsdeck-verify.env
mkdir -p /tmp/opsdeck-run
cp /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-backend/opsdeck-web/target/opsdeck-web.jar /tmp/opsdeck-run/app.jar
cd /tmp/opsdeck-run
OPSDECK_DB_URL="jdbc:mysql://$OPSDECK_DB_HOST:$OPSDECK_DB_PORT/opsdeck?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai" \
OPSDECK_DB_USER="$OPSDECK_DB_USER" OPSDECK_DB_PASSWORD="$OPSDECK_DB_PASSWORD" \
OPSDECK_REDIS_HOST="$OPSDECK_REDIS_HOST" OPSDECK_REDIS_PORT="$OPSDECK_REDIS_PORT" OPSDECK_REDIS_PASSWORD="$OPSDECK_REDIS_PASSWORD" \
OPSDECK_CRYPTO_KEY='至少16个字符的测试密钥' \
java -jar app.jar > server.log 2>&1 &
sleep 6
```

Expected: 日志出现 `Started OpsdeckApplication`；`curl -s http://127.0.0.1:8080/api/system/ping` 返回 `"code":0`；`GET /api/system/config` 返回 5 项；`POST /api/system/config/update` 改间隔后再读回。

- [ ] **Step 3: 接口回归（固定路径 + 字符串 ID）**

```bash
curl -s 'http://127.0.0.1:8080/api/server/page?pageNum=1&pageSize=10'
curl -s 'http://127.0.0.1:8080/api/service/page?pageNum=1&pageSize=10'
curl -s 'http://127.0.0.1:8080/api/instance/page?pageNum=1&pageSize=10'
curl -s 'http://127.0.0.1:8080/api/deploy/page?pageNum=1&pageSize=10'
curl -s 'http://127.0.0.1:8080/api/dashboard/summary'
```

Expected: 均 `code:0`；任何 `id` 字段为带引号的字符串。

- [ ] **Step 4: `build_no` 与落盘验收**

```bash
SID=$(curl -s -X POST 'http://127.0.0.1:8080/api/service/create' \
  -H 'Content-Type: application/json' \
  -d '{"serviceCode":"e2e-demo","serviceName":"端到端演示"}' \
  | grep -o '"data":"[^"]*"' | cut -d'"' -f4)
printf 'A' > /tmp/a.jar
printf 'B' > /tmp/b.jar
V1=$(curl -s -X POST 'http://127.0.0.1:8080/api/service/version/upload' \
  -F "serviceId=$SID" -F 'versionNo=1.2.0' -F 'file=@/tmp/a.jar' | grep -o '"data":"[^"]*"' | cut -d'"' -f4)
V2=$(curl -s -X POST 'http://127.0.0.1:8080/api/service/version/upload' \
  -F "serviceId=$SID" -F 'versionNo=1.2.0' -F 'file=@/tmp/b.jar' | grep -o '"data":"[^"]*"' | cut -d'"' -f4)
curl -s "http://127.0.0.1:8080/api/service/version/page?serviceId=$SID"
ls /tmp/opsdeck-run/.work/storage/e2e-demo/
```

Expected: 列表出现 `1.2.0#1` 与 `1.2.0#2`；目录下两个 jar 文件名分别为 `e2e-demo-1.2.0-1.jar`、`e2e-demo-1.2.0-2.jar`。再次上传 `/tmp/a.jar` 应返回 30012（文件未变化，已存在为 `1.2.0#1`）。删除 `#2` 后再传一个不同的 `c.jar`，应得到 `#3`（号段不复用）。

- [ ] **Step 5: Agent 直连验证**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-agent && mvn -q clean package
mkdir -p /tmp/opsdeck-agent-e2e/.work
cat > /tmp/opsdeck-agent-e2e/agent.properties <<'EOF'
opsdeck.agent.server=http://127.0.0.1:8080
opsdeck.agent.port=19781
opsdeck.agent.workDir=/tmp/opsdeck-agent-e2e/.work
EOF
CODE=$(curl -s -X POST 'http://127.0.0.1:8080/api/server/createRegisterCode' \
  | grep -o '"data":"[^"]*"' | cut -d'"' -f4)
printf 'opsdeck.agent.code=%s\n' "$CODE" >> /tmp/opsdeck-agent-e2e/agent.properties
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-agent
java -jar target/agent.jar --config /tmp/opsdeck-agent-e2e/agent.properties > /tmp/opsdeck-agent-e2e/agent.log 2>&1 &
sleep 4
TOKEN=$(grep '^token=' /tmp/opsdeck-agent-e2e/.work/agent.state | cut -d= -f2)
curl -s -H "X-Agent-Token: $TOKEN" http://127.0.0.1:19781/healthz
curl -s -H "X-Agent-Token: $TOKEN" http://127.0.0.1:19781/metrics
curl -s -X POST -H "X-Agent-Token: $TOKEN" \
  -H 'Content-Type: application/json' -d '{"type":"DIR_TEST","params":{"dir":"/tmp/opsdeck-agent-e2e/testdir"}}' \
  http://127.0.0.1:19781/exec
```

Expected: healthz 返回版本/端口；metrics 含 `memTotalMb`/`memUsedMb`/`diskTotalMb`/`diskUsedMb`；exec 返回 `exitStatus:0`。平台服务器列表出现该 Agent，状态在线。

- [ ] **Step 6: 验证令牌重置顺序**

```bash
# 平台调用重置令牌；随后检查
curl -s -X POST 'http://127.0.0.1:8080/api/server/resetToken?id=<serverId>'
# Agent 侧令牌应已更新，平台 healthz 仍通过
```

Expected: 重置后平台探活仍为在线；若先停 Agent 再点重置，接口报错且库内 `agent_token` 不变。

- [ ] **Step 7: 前端构建与页面冒烟**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck/opsdeck-ui && npm run build
```

Expected: 构建成功。启动 `npm run dev` 后逐页检查：服务器列表两个 tab、服务详情版本分组、部署弹窗服务器过滤、系统设置保存。验证完停止 dev 进程。

- [ ] **Step 8: 停止所有进程并同步文档**

```bash
pkill -f '/tmp/opsdeck-run/app.jar' || true
pkill -f '/tmp/opsdeck-agent-e2e' || true
pkill -f 'vite' || true
```

文档同步：
- 设计 8.4 增加 `POST /api/service/version/cleanFile`（`versionId`；被实例引用拒绝、仅禁用版本可清理）；变更记录 v0.14。
- 表设计第十章变更记录补 v1.3.2（仅语义说明，无 DDL）；若无需改结构，注明「接口补充，无表结构变更」。
- README 更新模块/包/Controller 名称、Agent 配置（`opsdeck.agent.port` / `allowIps` / `allowRoots`）、前端 API 模块名。
- 记录实现偏差（如 Agent `allowRoots` 为空时接受任意安全绝对路径）。

- [ ] **Step 9: 提交**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck
git add -A && git commit -m "test: 完成 v1.3.1 数据库升级与三工程端到端验证，同步文档"
```

---

## Self-Review

- **Spec coverage:** 表设计 v1.3.1 的 10 张表、枚举、索引均在 Task 1/2/5/6/7/8/9 覆盖；设计 ADR-005（直连）、ADR-015（端口合并）、ADR-016（配置入库）、ADR-017（build_no）、7.3 落盘、7.4 部署、7.9 上传、8.1~8.5 接口、9.4 前端交互均有对应任务；PRD FR-01~FR-17 的字段/流程在 Task 2/7/8/9/12/13 覆盖。
- **类型一致性:** `MetricSample`、`MetricLatest`、`VersionFileName`、`VersionStorage`、`JdkResolver` 的签名在前后任务中保持一致；`RemoteChannel` 新增 `metrics()`/`download()` 在 Task 4 定义、Task 5/7/9 使用。
- **Review Focus:** 雪花 ID（Task 6/10/11/15 验证）、build_no（Task 7 测试 + Task 15 验证）、令牌重置顺序（Task 4 + Task 15）、REPO 落点（Task 7/9/15）、指标总量/NULL（Task 5 测试）。
- **已知缺口:** 设计 8.4 未列 `cleanFile`，已按用户确认新增并在 Task 15 回写文档；Agent `allowRoots` 配置项未出现在原 README，Task 15 补文档。
