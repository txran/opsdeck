# 服务器端口池与统一端口分配 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 运行节点按服务器配置服务端口池，平台在池内为新实例自动分配端口；移除服务默认端口。

**Architecture:** 端口池存在 `opsdeck_server` 上，分配和校验由 `opsdeck-module-app` 部署模块负责；`opsdeck-server` 只提供配置字段、范围和校验工具。数据库唯一约束与远端端口预检保持为最终防线。

**Tech Stack:** Spring Boot 3.5 / Java 21 / MyBatis-Plus / MySQL 8 / Vue 3 + Element Plus

**Spec:** `docs/superpowers/specs/2026-12-22-server-port-pool-design.md`

## Global Constraints

- 端口池起止范围为 `1024-65535`，且 `start <= end`；APP 运行节点必填，REPO 制品库必须为空。
- 新运行节点默认端口池 `20000-29999`；存量 APP 服务器迁移回填同一范围。
- 分配规则：在该服务器端口池内取未被任何未删除实例占用的最小端口；池耗尽时该服务器返回错误。
- 已有实例重新部署沿用原端口，不校验是否落在当前端口池内。
- 代码提交信息使用中文，并按仓库约定附 `Co-Authored-By: Claude Code <noreply@anthropic.com>`。
- 运行验证结束后按用户要求停止测试进程；用户明确要求保持运行的开发服务除外（当前 18080/5173 为用户要求启动的服务）。

---

### Task 1: 端口池领域规则与单元测试

**Files:**
- Create: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerPortPool.java`
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/server/manage/ServerPortPoolTest.java`

**Interfaces:**
- Produces:
  - `ServerPortPool.DEFAULT_START = 20000`、`DEFAULT_END = 29999`、`MIN_PORT = 1024`、`MAX_PORT = 65535`
  - `static void validate(Integer start, Integer end)`：为空、越界或 start > end 时抛 `BizException.paramError(...)`
  - `static boolean contains(Integer start, Integer end, int port)`：只有合法端口池且端口落在闭区间时返回 true

- [ ] **Step 1: 写失败测试**

```java
class ServerPortPoolTest {
    @Test void acceptsValidRange() {
        assertDoesNotThrow(() -> ServerPortPool.validate(20000, 29999));
        assertTrue(ServerPortPool.contains(20000, 29999, 20000));
        assertTrue(ServerPortPool.contains(20000, 29999, 29999));
        assertFalse(ServerPortPool.contains(20000, 29999, 19999));
    }

    @Test void rejectsMissingOrInvalidRange() {
        assertThrows(BizException.class, () -> ServerPortPool.validate(null, 29999));
        assertThrows(BizException.class, () -> ServerPortPool.validate(20000, null));
        assertThrows(BizException.class, () -> ServerPortPool.validate(1023, 20000));
        assertThrows(BizException.class, () -> ServerPortPool.validate(20000, 65536));
        assertThrows(BizException.class, () -> ServerPortPool.validate(30000, 20000));
    }

    @Test void containsReturnsFalseForMissingRange() {
        assertFalse(ServerPortPool.contains(null, null, 20000));
    }
}
```

- [ ] **Step 2: 运行测试确认失败**

Run: `mvn -q -f opsdeck-backend/pom.xml -pl opsdeck-web -am -Dtest=ServerPortPoolTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 编译失败，`ServerPortPool` 不存在。

- [ ] **Step 3: 实现 `ServerPortPool`**

实现上述四个常量与两个静态方法；错误消息统一为中文，例如 `服务端口池起始端口和结束端口不能为空`、`服务端口池必须在 1024 到 65535 之间，且起始端口不能大于结束端口`。

- [ ] **Step 4: 运行测试确认通过**

Run: 同 Step 2
Expected: `ServerPortPoolTest` 全部 PASS。

---

### Task 2: 服务器实体、接口、页面字段与 Agent 默认端口池

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/Server.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerCreateRequest.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerUpdateRequest.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerListVO.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/manage/ServerService.java`
- Modify: `opsdeck-backend/opsdeck-module-server/src/main/java/com/tang/wcg/opsdeck/server/agent/AgentService.java`
- Modify: `opsdeck-ui/src/views/server/ServerFormDialog.vue`
- Modify: `opsdeck-ui/src/views/server/ServerDetailView.vue`
- Modify: `opsdeck-ui/src/views/server/ServerListView.vue`
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/server/manage/ServerPortPoolServiceTest.java`

**Interfaces:**
- Consumes: `ServerPortPool` from Task 1.
- Produces:
  - `Server.servicePortStart` / `Server.servicePortEnd` 映射 `service_port_start` / `service_port_end`
  - `ServerListVO.servicePortStart` / `ServerListVO.servicePortEnd`
  - `ServerCreateRequest` / `ServerUpdateRequest` 增加同名字段
  - `ServerService` 创建/编辑 APP 时写入端口池，切换为 REPO 时清空端口池；VO 返回端口池

- [ ] **Step 1: 写失败测试**

在 `ServerPortPoolServiceTest` 中覆盖：
- APP 更新请求缺少端口池时抛 `BizException`；
- APP 更新合法端口池时 `Server` 实体写入起止端口；
- APP 切 REPO 时先显式清空端口池列，再改 `serverType`（复用 `ServerTypeSwitchUpdateTest` 的 mock/`InOrder` 写法，断言 `update(null, Wrapper)` 调用）；
- REPO 切 APP 时要求请求带端口池。
使用 `ServerService` 现有构造参数 mock，不启动 Spring。

Run: `mvn -q -f opsdeck-backend/pom.xml -pl opsdeck-web -am -Dtest=ServerPortPoolServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 新测试失败（字段/校验尚未实现）。

- [ ] **Step 2: 后端字段与校验**

- `Server` 增加两个 `Integer` 字段。
- `ServerCreateRequest` / `ServerUpdateRequest` 增加两个字段（不加条件 Bean Validation 注解，由 `ServerService` 按类型校验，以便 REPO 忽略字段）。
- `ServerService.create`：
  - APP：`ServerPortPool.validate(request.getServicePortStart(), request.getServicePortEnd())`，写入两列；
  - REPO：两列保持 null。
- `ServerService.update`：
  - `newType == APP`：`ServerPortPool.validate(request.getServicePortStart(), request.getServicePortEnd())`，写入两列；
  - `newType == REPO`：清空两列；APP→REPO 的 `lambdaUpdate` 补 `.set(Server::getServicePortStart, null).set(Server::getServicePortEnd, null)`，与 JDK/installRoot 清空放在一次更新里；
  - 切换 REPO→APP 时写入端口池并发布 JDK 扫描事件。
- `ServerListVO` 增加字段，`fillListVO` 赋值。
- `AgentService.register` 创建 APP 服务器时写入 `ServerPortPool.DEFAULT_START` / `DEFAULT_END`。

- [ ] **Step 3: 前端服务器表单/详情/列表**

- `ServerFormDialog.vue`：
  - `emptyForm`、编辑回显、保存 body 增加 `servicePortStart` / `servicePortEnd`，新增默认 `20000` / `29999`；
  - APP 类型显示“服务端口池”起止端口输入（`el-input-number`，min 1024，max 65535），带校验：必填、上限、结束不能小于起始；REPO 不显示也不提交；
  - 保存前校验，校验失败不提交。
- `ServerDetailView.vue`：APP 详情显示“服务端口池：`start-end`”。
- `ServerListView.vue`：APP 列表增加“端口池”列，REPO 不显示。

- [ ] **Step 4: 运行后端测试**

Run: `mvn -q -f opsdeck-backend/pom.xml -pl opsdeck-web -am -Dtest=ServerPortPoolTest,ServerPortPoolServiceTest,ServerTypeSwitchUpdateTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 全部 PASS。

---

### Task 3: 移除服务默认端口

**Files:**
- Modify: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/app/App.java`
- Modify: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/app/AppCreateRequest.java`
- Modify: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/app/AppUpdateRequest.java`
- Modify: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/app/AppVO.java`
- Modify: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/app/AppService.java`
- Modify: `opsdeck-ui/src/views/app/AppFormDialog.vue`
- Modify: `opsdeck-ui/src/views/app/AppListView.vue`
- Modify: `opsdeck-ui/src/views/app/AppDetailView.vue`

**Interfaces:**
- Produces: 服务创建/编辑/详情不再包含 `defaultPort`；实例端口只由部署时端口池分配决定。

- [ ] **Step 1: 删除后端字段与映射**

删除 `App.defaultPort`、请求 record 的 `defaultPort`、`AppVO.defaultPort` 及 `AppService` 中 set/get；确保全仓 `defaultPort` 只剩部署弹窗待 Task 4 清理。

- [ ] **Step 2: 删除前端默认端口 UI**

- `AppFormDialog.vue`：删除“默认端口”表单项、`emptyForm.defaultPort`、编辑回显；
- `AppListView.vue`：删除“默认端口”列；
- `AppDetailView.vue`：删除头部 `默认端口：...`。

- [ ] **Step 3: 编译验证**

Run: `mvn -q -f opsdeck-backend/pom.xml -pl opsdeck-web -am -DskipTests compile`
Expected: 编译通过。

---

### Task 4: 部署端口分配接口与端口池校验

**Files:**
- Create: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/deploy/PortAllocationRequest.java`
- Create: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/deploy/PortAllocationItem.java`
- Create: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/deploy/PortAllocationResult.java`
- Modify: `opsdeck-backend/opsdeck-module-app/src/main/java/com/tang/wcg/opsdeck/application/deploy/DeployService.java`
- Modify: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/deploy/DeployController.java`
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/application/deploy/DeployPortAllocationTest.java`
- Test: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/application/deploy/DeployPortPoolValidationTest.java`
- Modify: `opsdeck-backend/opsdeck-web/src/test/java/com/tang/wcg/opsdeck/application/deploy/DeployPrecheckVersionExistsOnceTest.java`

**Interfaces:**
- Produces:
  - `record PortAllocationRequest(@NotEmpty(message = "请选择服务器") List<Long> serverIds)`
  - `record PortAllocationItem(Long serverId, String serverName, Integer port, String error)`
  - `record PortAllocationResult(List<PortAllocationItem> items)`
  - `DeployService.allocatePorts(PortAllocationRequest request)`
  - `POST /api/deploy/allocate-ports`，`@PreAuthorize("hasAuthority('deploy:create')")`

- [ ] **Step 1: 写分配测试（RED）**

`DeployPortAllocationTest` 用 mock mapper/scope 构造 `DeployService`（参照 `DeployCreateKeepsOldVersionTest`），覆盖：
1. 池 `20000-29999`，已占用端口 `20000`、`20002` 时返回 `20001`；
2. 两台服务器共享相同池时分别返回各自的最小空闲端口；
3. 池 `20000-20001` 两端口都被占用时返回 `port == null`、`error` 非空；
4. REPO 服务器、未配置端口池服务器返回对应错误；
5. 空/重复 `serverIds` 去重后按唯一服务器返回结果。

`DeployPortPoolValidationTest` 覆盖：
1. 新实例端口不在服务器端口池内时 `create` 抛 `BizException`；
2. `precheck` 对新实例池外端口返回错误项（`passed=false`）；
3. 已有实例（`instanceId != null`）即使端口不在当前池内也通过端口池校验。

`DeployPrecheckVersionExistsOnceTest` 的 `appServer` 补上 `servicePortStart=20000`、`servicePortEnd=29999`，测试端口改为 `20000`、`20001`，保持其“只查一次版本文件”的原意。

Run: `mvn -q -f opsdeck-backend/pom.xml -pl opsdeck-web -am -Dtest=DeployPortAllocationTest,DeployPortPoolValidationTest,DeployPrecheckVersionExistsOnceTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 新测试/修改后的测试因缺少分配实现或端口池而失败。

- [ ] **Step 2: 实现分配服务与接口**

`DeployService.allocatePorts`：
- 取当前 `DataScope`，对 `serverIds` 去重；
- 一次查询所有未删除实例的 `serverId/port`（`instanceMapper.selectList` + `in(serverId)`），按服务器分组为占用端口集合；
- 每台服务器：`selectById` 后校验存在且在范围内、`APP`、端口池合法；在 `[start,end]` 从小到大找第一个未占用端口；找不到返回已耗尽错误；返回顺序与去重后的入参一致。
- 新增 `DeployController.allocatePorts` 映射 `/allocate-ports`。

`DeployService` 校验：
- `resolveTargets` 新实例分支（`instanceId == null`）在 `checkDeployable` 后校验 `ServerPortPool.contains(server.getServicePortStart(), server.getServicePortEnd(), item.port())`，否则抛 `BizException.paramError("端口 " + port + " 不在该服务器的服务端口池内")`；
- `precheck` 新实例分支添加相同错误（缺少端口池单独提示“请先为该服务器配置服务端口池”）；已有实例跳过端口池校验。

- [ ] **Step 3: 运行部署相关测试（GREEN）**

Run: `mvn -q -f opsdeck-backend/pom.xml -pl opsdeck-web -am -Dtest=DeployPortAllocationTest,DeployPortPoolValidationTest,DeployPrecheckVersionExistsOnceTest,DeployCreateKeepsOldVersionTest -Dsurefire.failIfNoSpecifiedTests=false test`
Expected: 全部 PASS。

---

### Task 5: 部署弹窗接入平台分配端口

**Files:**
- Modify: `opsdeck-ui/src/api/deploy.js`
- Modify: `opsdeck-ui/src/views/deploy/DeployCreateDialog.vue`

**Interfaces:**
- Consumes: `POST /api/deploy/allocate-ports` from Task 4。
- Produces: `allocateDeployPorts(serverIds)` API；新建实例表格显示分配端口并按分配结果提交。

- [ ] **Step 1: 增加 API**

```js
/** 按服务器端口池为新实例分配端口，入参 { serverIds: [] } */
export function allocateDeployPorts(serverIds) {
  return request.post('/deploy/allocate-ports', { serverIds })
}
```

- [ ] **Step 2: 改造部署弹窗**

- `loadServers` 得到 APP 服务器后，调用 `allocateDeployPorts(servers.map(s => s.id))`，保存 `serverId -> { port, error }` 映射；组件重置时清空。
- “在服务器上新建实例”表格增加“端口”列：有端口显示 `mono` 数字，无端口显示错误文案（红色提示）；不提供手填端口。
- `buildItems` 中新建实例使用 `allocation[row.id].port`，不再调用 `defaultPortOf`；若任一已选服务器无可用端口，`validate()` 提示“部分服务器没有可用端口，请检查端口池配置或占用情况”。
- 保留已有实例模式按 `row.port` 部署的行为。

- [ ] **Step 3: 前端构建验证**

Run: `cd opsdeck-ui && npm run build`
Expected: 构建通过。

---

### Task 6: 数据库脚本、全量验证与存量环境升级

**Files:**
- Create: `docs/03-数据库/sql/upgrade/20261222-01-server-port-pool.sql`
- Modify: `docs/03-数据库/sql/opsdeck_schema.sql`
- Modify: `docs/03-数据库/sql/opsdeck_schema_verify.sql`
- Modify: `docs/03-数据库/数据库表设计.md`（服务器表与 service 表字段说明）

**Interfaces:**
- Produces: 可幂等执行的升级脚本；全新建库脚本与校验脚本预期列数同步（server 32 列、services 12 列）。

- [ ] **Step 1: 写升级脚本**

脚本内容：
1. `opsdeck_server` 增加 `service_port_start` / `service_port_end`（先可空，带注释）；
2. 为存量 `server_type='APP'` 回填 `20000` / `29999`（只填 null 行）；
3. 加约束 `ck_service_port_pool`：
   `server_type='REPO'` 两列为空，或 `server_type='APP'` 两列非空且 `1024 <= start <= end <= 65535`；
4. 删除 `opsdeck_services.default_port`（先查列存在再执行，保证幂等）；
5. 末尾自检查询列/约束/空值计数。

同时把同样的列、注释、约束同步进 `opsdeck_schema.sql`，将 `opsdeck_schema_verify.sql` 的期望列数改为 server 32、services 12，并更新版本注释。

- [ ] **Step 2: 全量后端与前端验证**

Run:
- `mvn -q -f opsdeck-backend/pom.xml clean test`
- `cd opsdeck-ui && npm run build`

Expected: 后端全量测试 PASS，前端构建 PASS。

- [ ] **Step 3: 升级测试库并验证 Schema**

1. 备份：`mysqldump -h 192.168.5.200 -P 18306 -uroot -p'***' opsdeck > /tmp/opsdeck-pre-port-pool-20261223.sql`（临时备份，chmod 600）；
2. 执行 `mysql -h 192.168.5.200 -P 18306 -uroot -p'***' < docs/03-数据库/sql/upgrade/20261222-01-server-port-pool.sql`；
3. 执行 `opsdeck_schema_verify.sql`，确认列数结果全部 `OK`，且 `opsdeck_server` 的 APP 行端口池均为 `20000-29999`，`opsdeck_services` 无 `default_port`；
4. 重新打包并重启当前运行的后端 `18080`（使用新 jar），确认 `/api/system/ping` 可达，前端 `5173` 仍可访问。

- [ ] **Step 4: 提交**

使用中文提交信息，按任务拆分为清晰提交（例如 `feat: 运行节点增加服务端口池并统一分配部署端口`、`refactor: 移除服务默认端口`、`chore: 增加端口池数据库升级脚本`），并附 attribution。
