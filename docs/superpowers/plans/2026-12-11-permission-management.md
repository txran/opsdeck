# 权限管理（二期）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给 OpsDeck 增加登录、用户/角色/权限/部门/环境管理、按（部门, 环境）隔离的数据权限，以及全请求操作台账。

**Architecture:** Spring Security + Spring Session Redis + Cookie；登录分两步（密码 → 选部门/环境）；用户多角色，角色绑代码定义的权限树；业务数据全部带 `department_id + environment_id`，Service 层按当前上下文过滤；操作台账由 Filter 异步落库。

**Tech Stack:** Java 21、Spring Boot 3.5.16、Spring Security 6、Spring Session Redis、MyBatis-Plus、MySQL 8、Redis、Vue 3 + Element Plus、`sm-crypto`。

**Spec:**
- [二期 PRD-权限管理](../../01-需求/微服务运维管理平台二期PRD-权限管理.md)
- [ADR-0001：环境归属部门，登录使用单一（部门, 环境）上下文](../../adr/0001-department-owned-environment-and-single-scope.md)
- [技术设计第十六章](../../02-设计/微服务运维管理平台-技术设计文档.md)
- [数据库表设计 v1.4.0](../../03-数据库/数据库表设计.md)

## Global Constraints

- 后端 Java 21，Spring Boot 3.5.16；不引入 Flyway，表结构用 `docs/03-数据库/sql/upgrade/` 手工脚本。
- 业务模块（`opsdeck-module-*`）不出现 `@RestController`；Controller 只放 `opsdeck-web`。
- 不建物理外键；逻辑删除继续用 `deleted = 0 / 本行 id`。
- 所有新增表/字段必须同步 `opsdeck_schema.sql`、`opsdeck_schema_verify.sql`、数据库表设计文档。
- 所有接口必须登录（白名单除外）；接口权限用 `@PreAuthorize`；前端隐藏不作为安全边界。
- 数据权限必须在 Service 层强制；详情/写操作先按 ID 取数再校验范围。
- 台账异步写，失败不阻断业务；敏感字段脱敏；只追加、不提供改/删接口。
- 密码前端 SM2 加密；后端 PBKDF2-HMAC-SM3（10 万次 + 16 字节盐）；数据库不存明文/可逆密文。
- 提交信息用中文；每个任务完成后运行相关测试；运行测试后结束进程。
- 生产为内网 HTTP；不引入 HTTPS，密码字段单独 SM2；会话 Cookie `HttpOnly` + `SameSite=Lax`。

## Review Focus

- **401/403 不能被现有 `GlobalExceptionHandler` 吞成 HTTP 200**：安全异常必须走 `AuthenticationEntryPoint` / `AccessDeniedHandler`，返回 HTTP 401/403。
- **详情接口越权**：按 ID 取数后必须校验 `department_id`/`environment_id`，不能只靠列表过滤。
- **会话序列化**：`UserPrincipal` 必须可序列化；切换上下文后新的 `SecurityContext` 要写回 Redis Session。
- **部署目标校验**：服务与目标服务器必须同部门+环境；REPO 也必须同范围；不能只校验在线。
- **台账队列满/写库失败**：业务响应必须已完成；不能因台账异常回滚业务。
- **迁移回填**：六张业务表先回填 `1/1` 再加 NOT NULL；漏表会导致启动后查询报错。

---

### Task 1: 表结构与迁移脚本

**Files:**
- Modify: `docs/03-数据库/sql/opsdeck_schema.sql`
- Create: `docs/03-数据库/sql/upgrade/20261211-01-permission-management.sql`
- Modify: `docs/03-数据库/sql/opsdeck_schema_verify.sql`
- Modify: `docs/03-数据库/数据库表设计.md`

**Interfaces:**
- Produces: 19 张表；六张业务表带 `department_id`、`environment_id`；`opsdeck_department(1, HQ, 总部)`、`opsdeck_environment(1, 1, dev, dev)`、`opsdeck_role(1, SUPER_ADMIN)`。

- [ ] **Step 1: 在测试库执行升级脚本**

Run:
```bash
mysql -h192.168.5.200 -P18306 -uroot -proot opsdeck < docs/03-数据库/sql/upgrade/20261211-01-permission-management.sql
```
Expected: 无报错；`SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='opsdeck'` 返回 19。

- [ ] **Step 2: 校验列与索引**

Run:
```bash
mysql -h192.168.5.200 -P18306 -uroot -proot opsdeck < docs/03-数据库/sql/opsdeck_schema_verify.sql
```
Expected: 第 2 段 `result` 全部 `OK`；`opsdeck_server`/`opsdeck_services` 的唯一索引包含 `department_id, environment_id`。

- [ ] **Step 3: 校验存量回填**

Run:
```sql
SELECT COUNT(*) FROM opsdeck_server WHERE department_id IS NULL OR environment_id IS NULL;
SELECT COUNT(*) FROM opsdeck_services WHERE department_id IS NULL OR environment_id IS NULL;
SELECT COUNT(*) FROM opsdeck_service_version WHERE department_id IS NULL OR environment_id IS NULL;
SELECT COUNT(*) FROM opsdeck_service_instance WHERE department_id IS NULL OR environment_id IS NULL;
SELECT COUNT(*) FROM opsdeck_deploy_task WHERE department_id IS NULL OR environment_id IS NULL;
SELECT COUNT(*) FROM opsdeck_release_record WHERE department_id IS NULL OR environment_id IS NULL;
```
Expected: 全部 0。

- [ ] **Step 4: Commit**

```bash
git add docs/03-数据库 docs/01-需求/微服务运维管理平台二期PRD-权限管理.md docs/adr docs/02-设计/微服务运维管理平台-技术设计文档.md docs/README.md
git commit -m "docs: 新增权限管理二期文档与表结构"
```

---

### Task 2: `opsdeck-module-system` 模块骨架与密码编码器

**Files:**
- Modify: `opsdeck-backend/pom.xml`（modules 增加 `opsdeck-module-system`）
- Create: `opsdeck-backend/opsdeck-module-system/pom.xml`
- Create: `opsdeck-backend/opsdeck-module-system/src/main/java/com/tang/wcg/opsdeck/system/auth/Pbkdf2Sm3PasswordEncoder.java`
- Create: `opsdeck-backend/opsdeck-module-system/src/test/java/com/tang/wcg/opsdeck/system/auth/Pbkdf2Sm3PasswordEncoderTest.java`

**Interfaces:**
- Produces: `Pbkdf2Sm3PasswordEncoder implements PasswordEncoder`；`encode(String) -> String`；`matches(CharSequence, String) -> boolean`。

- [ ] **Step 1: 写失败测试**

```java
class Pbkdf2Sm3PasswordEncoderTest {
    private final Pbkdf2Sm3PasswordEncoder encoder = new Pbkdf2Sm3PasswordEncoder();

    @Test
    void encodes_with_algorithm_prefix_and_matches() {
        String hash = encoder.encode("Admin@123");
        assertTrue(hash.startsWith("{pbkdf2-sm3}$100000$"));
        assertTrue(encoder.matches("Admin@123", hash));
        assertFalse(encoder.matches("wrong", hash));
    }

    @Test
    void same_password_gets_different_salt() {
        assertNotEquals(encoder.encode("Admin@123"), encoder.encode("Admin@123"));
    }

    @Test
    void malformed_hash_returns_false_instead_of_throwing() {
        assertFalse(encoder.matches("x", "not-a-hash"));
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system -Dtest=Pbkdf2Sm3PasswordEncoderTest test`
Expected: 编译失败（类不存在）。

- [ ] **Step 3: 实现**

用 BouncyCastle `PKCS5S2ParametersGenerator(new SM3Digest())`：`init(passwordBytes, salt16, 100000)`，`generateDerivedParameters(256)` 取 32 字节；输出 `{pbkdf2-sm3}$100000$<Base64(salt)>$<Base64(hash)>`；`matches` 解析失败返回 false，比较用 `MessageDigest.isEqual`。

- [ ] **Step 4: 运行确认通过**

Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system -Dtest=Pbkdf2Sm3PasswordEncoderTest test`
Expected: BUILD SUCCESS，3 个测试通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/pom.xml opsdeck-backend/opsdeck-module-system
git commit -m "feat: 新增权限管理模块与国密密码编码器"
```

---

### Task 3: 部门与环境服务

**Files:**
- Create: `.../system/dept/Department.java`、`DepartmentMapper.java`、`DepartmentService.java`
- Create: `.../system/env/Environment.java`、`EnvironmentMapper.java`、`EnvironmentService.java`
- Test: `DepartmentServiceTest.java`、`EnvironmentServiceTest.java`

**Interfaces:**
- `DepartmentService.create(DeptCreateRequest)`：同事务插入部门与 `dev` 环境；返回部门 ID。
- `DepartmentService.tree()`、`update`、`delete`、`setStatus`、`subtreeIds(Long deptId)`。
- `EnvironmentService.listByDepartment(Long deptId)`、`create/update/delete/setStatus`。
- `EnvironmentService.validateScopePair(Long deptId, Long envId)`：环境必须属于部门子树。

- [ ] **Step 1: 写失败测试**

```java
@Test
void create_department_creates_dev_environment() {
    when(deptMapper.insert(any())).thenAnswer(inv -> { ((Department) inv.getArgument(0)).setId(10L); return 1; });
    Long id = departmentService.create(new DeptCreateRequest("研发部", "RND", null, 0));
    assertEquals(10L, id);
    verify(envMapper).insert(argThat(e -> "dev".equals(e.getEnvCode()) && e.getDepartmentId().equals(10L)));
}

@Test
void delete_department_with_environment_is_rejected() {
    when(deptMapper.selectById(10L)).thenReturn(dept(10L));
    when(envMapper.selectCount(any())).thenReturn(1L);
    assertThrows(BizException.class, () -> departmentService.delete(10L));
}

@Test
void last_environment_cannot_be_deleted_or_disabled() {
    when(envMapper.selectCount(any())).thenReturn(1L);
    assertThrows(BizException.class, () -> environmentService.delete(20L));
    assertThrows(BizException.class, () -> environmentService.setStatus(20L, false));
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system -Dtest='DepartmentServiceTest,EnvironmentServiceTest' test`
Expected: 编译失败。

- [ ] **Step 3: 实现**

- `Department`、`Environment` 继承 `BaseEntity`，加 `@TableName`。
- 删除前检查子部门、环境、用户授权、业务数据引用（业务表查询放 `DataReferenceChecker` 接口，`opsdeck-module-system` 不直接依赖 app/server；接口由 `opsdeck-web` 或 app 实现）。
- `subtreeIds` 用递归查询 `parent_id`，返回 Set。
- 环境删除/禁用前检查是否最后一个环境。

- [ ] **Step 4: 运行确认通过**
Run: 同 Step 2。Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-module-system
git commit -m "feat: 实现部门与环境管理服务"
```

---

### Task 4: 用户、角色与授权范围服务

**Files:**
- Create: `.../system/user/{User,UserMapper,UserService,UserRole,UserRoleMapper}.java`
- Create: `.../system/role/{Role,RoleMapper,RoleService,RolePermission,RolePermissionMapper}.java`
- Create: `.../system/scope/{UserScope,UserScopeMapper,UserScopeService}.java`
- Test: `UserServiceTest`、`RoleServiceTest`、`UserScopeServiceTest`

**Interfaces:**
- `UserService.create/update/delete/setStatus/resetPassword/page/detail`；`create` 用 `Pbkdf2Sm3PasswordEncoder` 写 `password_hash`，`must_change_password=1`。
- `RoleService.create/update/delete/setStatus/page/detail/updatePermissions`；`SUPER_ADMIN` 不可删、不可改编码。
- `UserScopeService.replaceScopes(userId, List<ScopePair>)`：校验每个环境属于部门子树；`scopesOf(userId)`。

- [ ] **Step 1: 写失败测试**

```java
@Test
void create_user_hashes_password_and_requires_change() {
    userService.create(new UserCreateRequest("zhangsan", "张三", "Admin@123", List.of(1L), List.of(pair(1L, 1L))));
    verify(userMapper).insert(argThat(u ->
        u.getPasswordHash().startsWith("{pbkdf2-sm3}$100000$") && u.getMustChangePassword() == 1));
}

@Test
void cannot_disable_last_enabled_super_admin() {
    when(userMapper.countEnabledSuperAdmins()).thenReturn(1L);
    assertThrows(BizException.class, () -> userService.setStatus(1L, false));
}

@Test
void scope_environment_must_belong_to_department_subtree() {
    when(deptService.subtreeIds(2L)).thenReturn(Set.of(2L, 3L));
    when(envMapper.selectById(9L)).thenReturn(env(9L, 4L)); // 属于别的部门
    assertThrows(BizException.class, () -> userScopeService.replaceScopes(1L, List.of(pair(2L, 9L))));
}

@Test
void role_with_users_cannot_be_deleted() {
    when(userRoleMapper.selectCount(any())).thenReturn(1L);
    assertThrows(BizException.class, () -> roleService.delete(5L));
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system -Dtest='UserServiceTest,RoleServiceTest,UserScopeServiceTest' test`
Expected: 编译失败。

- [ ] **Step 3: 实现**

- 关系表实体 `UserRole`、`RolePermission`、`UserScope`；`replaceScopes` 逻辑删除旧行后批量插入。
- `UserService.setStatus`、`delete` 检查不能操作自己，且不能移除最后一个启用的 `SUPER_ADMIN`。
- 角色删除前检查 `opsdeck_user_role` 引用；内置角色拒绝。
- 用户名唯一索引异常转 `BizException` 40031。

- [ ] **Step 4: 运行确认通过**
Run: 同 Step 2。Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-module-system
git commit -m "feat: 实现用户、角色与授权范围管理"
```

---

### Task 5: 权限目录、登录与预认证

**Files:**
- Create: `.../system/permission/{Permission,PermissionMapper,PermissionCatalog,PermissionInitializer,PermissionService}.java`
- Create: `.../system/auth/{UserPrincipal,AuthService,LoginAttemptService,PreAuthTokenService,LoginResult,ScopeOption}.java`
- Create: `.../system/auth/LoginRequest.java`、`SelectScopeRequest.java`、`SwitchScopeRequest.java`
- Test: `PermissionCatalogTest`、`AuthServiceTest`、`PermissionInitializerTest`

**Interfaces:**
- `PermissionCatalog.nodes()`：代码定义的权限树，含 `perm_code`、`perm_name`、`perm_type`、`route_path`、`component`、`icon`、`sort`、子节点。
- `PermissionInitializer.run()`：启动时按 `perm_code` 插入缺失、更新结构字段。
- `AuthService.login(LoginRequest) -> LoginResult`（`needScope`、`preAuthToken`、`scopes`、`currentScope`）。
- `AuthService.selectScope(String preAuthToken, Long deptId, Long envId) -> UserPrincipal`。
- `AuthService.switchScope(Long deptId, Long envId) -> UserPrincipal`。
- `AuthService.changePassword(Long userId, String oldCipher, String newCipher)`。

- [ ] **Step 1: 写失败测试**

```java
@Test
void login_with_one_scope_returns_session_directly() {
    when(userService.findByUsername("admin")).thenReturn(enabledAdmin());
    when(scopeService.scopesOf(1L)).thenReturn(List.of(pair(1L, 1L)));
    when(passwordEncoder.matches(any(), any())).thenReturn(true);
    LoginResult r = authService.login(loginRequest("admin", "Admin@123"));
    assertFalse(r.needScope());
    assertNotNull(r.currentScope());
}

@Test
void login_with_multiple_scopes_returns_pre_auth_token() {
    when(scopeService.scopesOf(1L)).thenReturn(List.of(pair(1L, 1L), pair(1L, 2L)));
    LoginResult r = authService.login(loginRequest("admin", "Admin@123"));
    assertTrue(r.needScope());
    assertNotNull(r.preAuthToken());
}

@Test
void five_failures_lock_account() {
    when(loginAttemptService.isLocked("admin", "127.0.0.1")).thenReturn(true);
    assertThrows(BizException.class, () -> authService.login(loginRequest("admin", "x")));
}

@Test
void catalog_contains_system_menu_and_server_create() {
    Set<String> codes = PermissionCatalog.allCodes();
    assertTrue(codes.contains("menu:system"));
    assertTrue(codes.contains("server:create"));
    assertTrue(codes.contains("system:audit:query"));
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system -Dtest='PermissionCatalogTest,AuthServiceTest,PermissionInitializerTest' test`
Expected: 编译失败。

- [ ] **Step 3: 实现**

- `PermissionCatalog` 按 PRD 第九/十章与 16.4 的权限码定义树；`allCodes` 递归收集 `DIR`/`MENU`/`BUTTON`。
- `AuthService.login`：校验时间戳/随机数（`LoginAttemptService` 里用 Redis）、SM2 解密、查用户、状态、锁定、密码；单范围直接返回 principal，多范围生成 `preAuthToken`（Redis `opsdeck:auth:pre:{token}` TTL 5 分钟）。
- `UserPrincipal` 实现 `Serializable`，字段见 16.5。
- `selectScope` 校验 `preAuthToken`、用户状态、`UserScopeService` 授权对，构建 principal。
- `switchScope` 从当前 principal 取 userId，校验新授权对。
- `PermissionInitializer implements ApplicationRunner`，启动时同步。

- [ ] **Step 4: 运行确认通过**
Run: 同 Step 2。Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-module-system
git commit -m "feat: 实现权限目录与两步登录"
```

---

### Task 6: Spring Security 过滤器链与认证接口

**Files:**
- Modify: `opsdeck-backend/opsdeck-web/pom.xml`（security、session-data-redis、security-test）
- Create: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/config/SecurityConfig.java`
- Create: `.../web/config/RestAuthenticationEntryPoint.java`、`RestAccessDeniedHandler.java`
- Create: `.../web/auth/AuthController.java`
- Create: `.../web/auth/LoginRequest.java`、`SelectScopeRequest.java`、`SwitchScopeRequest.java`、`ChangePasswordRequest.java`
- Test: `AuthControllerSecurityTest`（`@WebMvcTest` + `spring-security-test`）

**Interfaces:**
- `POST /api/auth/login` → `Result<LoginResult>`
- `POST /api/auth/selectScope` → `Result<MeVO>`
- `POST /api/auth/switchScope` → `Result<MeVO>`
- `GET /api/auth/me` → `Result<MeVO>`
- `POST /api/auth/logout` → `Result<Void>`
- `POST /api/auth/changePassword` → `Result<Void>`

- [ ] **Step 1: 写失败测试**

```java
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerSecurityTest {
    @Autowired MockMvc mvc;

    @Test void unauthenticated_request_returns_401_json() throws Exception {
        mvc.perform(get("/api/server/page"))
           .andExpect(status().isUnauthorized())
           .andExpect(jsonPath("$.code").value(40100));
    }

    @Test void login_is_permit_all() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(APPLICATION_JSON).content("{}"))
           .andExpect(status().isOk());
    }
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-web -Dtest=AuthControllerSecurityTest test`
Expected: 编译失败/401 断言失败。

- [ ] **Step 3: 实现**

- `SecurityConfig`：禁用 CSRF；`sessionManagement` 最大会话数；`authorizeHttpRequests` 白名单 `/api/auth/login`、`/api/auth/selectScope`、`/api/system/crypto`、`/api/agent/**`、`/actuator/health`、`/error`；其余 `authenticated()`；`@EnableMethodSecurity`。
- `RestAuthenticationEntryPoint` 写 HTTP 401 + `Result(40100)`；`RestAccessDeniedHandler` 写 HTTP 403 + `Result(40300)`。
- `AuthController` 调 `AuthService`；`selectScope`/`switchScope` 后用 `SecurityContextRepository.saveContext` 写回 Redis Session。
- `MeVO` 由 `AuthService.me(principal)` 组装用户、当前上下文、授权范围、权限码、菜单树。
- `SecurityConfig` 注册 `PasswordEncoder` 为 `Pbkdf2Sm3PasswordEncoder`；`AuthenticationManager` 用 `DaoAuthenticationProvider` + `UserDetailsService`。

- [ ] **Step 4: 运行确认通过**
Run: 同 Step 2。Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-web
git commit -m "feat: 接入 Spring Security 会话与认证接口"
```

---

### Task 7: 系统管理接口与现有接口权限注解

**Files:**
- Create: `.../web/system/{DeptController,EnvController,UserController,RoleController,PermissionController,AuditController}.java`
- Modify: 现有 Controller（`ServerController`、`ServiceController`、`VersionController`、`InstanceController`、`DeployController`、`ReleaseController`、`DashboardController`、`SystemController`）
- Test: `SystemControllerSecurityTest`、`PermissionAnnotationTest`

**Interfaces:**
- 系统管理接口路径见技术设计 16.7；全部 `@PreAuthorize("hasRole('SUPER_ADMIN')")`。
- 现有接口按 16.7 的权限码加 `@PreAuthorize("hasAuthority('...')")`。

- [ ] **Step 1: 写失败测试**

```java
@Test void normal_user_cannot_access_system_user_page() throws Exception {
    mvc.perform(get("/api/system/user/page").with(user("u").authorities(new SimpleGrantedAuthority("menu:server"))))
       .andExpect(status().isForbidden())
       .andExpect(jsonPath("$.code").value(40300));
}

@Test void server_create_requires_permission() throws Exception {
    mvc.perform(post("/api/server/create").with(user("u").authorities(new SimpleGrantedAuthority("server:query"))))
       .andExpect(status().isForbidden());
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-web -Dtest='SystemControllerSecurityTest,PermissionAnnotationTest' test`
Expected: 403 断言失败。

- [ ] **Step 3: 实现**

Controller → Service 映射：

| 接口 | 权限码/角色 |
|---|---|
| `/api/server/**` 查询 | `server:query` |
| `/api/server/create` | `server:create` |
| `/api/server/update`、`setDefaultJdk`、`resetToken` | `server:update` |
| `/api/server/delete` | `server:delete` |
| `/api/server/createRegisterCode`、`scanJdk` | `server:agent:install` |
| `/api/instance/adopt` | `server:adopt` |
| `/api/service/page|detail|list`、`/api/service/release/page`、`/api/deploy/page|detail` | `service:query` / `deploy:query`（按路径） |
| `/api/service/create` | `service:create` |
| `/api/service/update` | `service:update` |
| `/api/service/delete` | `service:delete` |
| `/api/service/version/upload` | `version:upload` |
| `/api/service/version/setEnabled` | `version:enable` / `version:disable`（按参数） |
| `/api/service/version/download` | `version:download` |
| `/api/service/version/delete`、`cleanFile` | `version:clean` |
| `/api/instance/updateConfig` | `instance:update` |
| `/api/instance/start|stop|restart|batchStartStop` | `instance:start` / `instance:stop` |
| `/api/instance/rollback` | `deploy:rollback` |
| `/api/deploy/create`、`precheck` | `deploy:create` |
| `/api/deploy/retry` | `deploy:retry` |
| 系统管理 | `hasRole('SUPER_ADMIN')` |

`setEnabled` 参数含 `enabled`，用 `@PreAuthorize("@perm.hasAny('version:enable','version:disable')")` 并在 Service 内按值校验；或拆成两个动作。实现时优先用 `@PreAuthorize("@perm.has('version:enable') or @perm.has('version:disable')")`。

- [ ] **Step 4: 运行确认通过**
Run: 同 Step 2。Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-web
git commit -m "feat: 新增系统管理接口并接入接口权限"
```

---

### Task 8: 数据权限接入

**Files:**
- Create: `.../system/scope/{DataScope,DataScopeService,DataScopeGuard}.java`
- Modify: `opsdeck-module-server` 的 `ServerService`/`ServerMapper`
- Modify: `opsdeck-module-app` 的 `AppService`、`AppVersionService`、`InstanceService`、`DeployService`、`ReleaseRecordService`、`DashboardService`
- Test: `DataScopeServiceTest`、`DataScopeGuardTest`、`ServerDataScopeTest`、`ServiceDataScopeTest`、`DeployDataScopeTest`

**Interfaces:**
- `record DataScope(Long departmentId, Long environmentId, Set<Long> departmentIds, boolean superAdmin)`
- `DataScopeService.current()` 从 `SecurityContext` 取 `UserPrincipal`。
- `DataScopeGuard.requireInScope(Long departmentId, Long environmentId)` 不匹配抛 `BizException(40301)`。
- 业务 Service 的列表查询追加 `department_id IN (:ids) AND environment_id = :envId`；详情/写操作先 `requireInScope`。

- [ ] **Step 1: 写失败测试**

```java
@Test
void list_servers_is_scoped_to_current_department_and_environment() {
    loginAs(1L, 1L, Set.of(1L, 2L));
    serverService.page(new ServerQuery());
    verify(serverMapper).selectPage(any(), argThat(w ->
        w.getSqlSegment().contains("department_id") && w.getSqlSegment().contains("environment_id")));
}

@Test
void detail_of_other_environment_is_rejected() {
    loginAs(1L, 1L, Set.of(1L));
    when(serverMapper.selectById(9L)).thenReturn(server(9L, 1L, 2L)); // env 2
    assertThrows(BizException.class, () -> serverService.detail(9L));
}

@Test
void create_service_stamps_current_scope_and_ignores_request_fields() {
    loginAs(2L, 3L, Set.of(2L));
    appService.create(new AppCreateRequest("order", "订单", 8080, null, null, null, null));
    verify(appMapper).insert(argThat(a -> a.getDepartmentId().equals(2L) && a.getEnvironmentId().equals(3L)));
}

@Test
void deploy_target_must_match_service_scope() {
    loginAs(1L, 1L, Set.of(1L));
    assertThrows(BizException.class, () -> deployService.create(requestWithServer(9L, 1L, 2L)));
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-server,opsdeck-module-app -Dtest='DataScope*Test,ServerDataScopeTest,ServiceDataScopeTest,DeployDataScopeTest' test`
Expected: 编译失败或断言失败。

- [ ] **Step 3: 实现**

- 实体加 `departmentId`、`environmentId` 字段；Mapper 查询用 `LambdaQueryWrapper` 追加条件。
- `ServerService`：列表/详情/更新/删除/扫描 JDK/指标/实例列表全部按 scope；`create` 写当前范围；`list` 下拉也按 scope。
- `AppService`/`AppVersionService`：服务列表/详情/更新/删除按 scope；上传版本从服务带出归属；下载/清理/启停/删除版本按 scope；`exists` 也校验。
- `InstanceService`：列表/详情/日志/启停/改配置/纳管按 scope；实例创建继承服务器，并校验服务同范围。
- `DeployService`：预检/创建/重试/详情按 scope；目标服务器必须与服务同部门+环境；部署任务的 `department_id`/`environment_id` 写当前范围；REPO 匹配同范围。
- `ReleaseRecordService`：写入带当前范围；查询按 scope。
- `DashboardService`：所有统计按 scope。

- [ ] **Step 4: 运行确认通过**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-server,opsdeck-module-app test`
Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-module-server opsdeck-backend/opsdeck-module-app
git commit -m "feat: 业务数据接入部门与环境数据权限"
```

---

### Task 9: 操作台账

**Files:**
- Create: `.../system/audit/{AuditLog,AuditLogMapper,AuditLogService,AuditLogQueue,SensitiveDataMasker}.java`
- Create: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/config/AuditLogFilter.java`
- Create: `opsdeck-backend/opsdeck-web/src/main/java/com/tang/wcg/opsdeck/web/config/AuditCodeAdvice.java`
- Test: `SensitiveDataMaskerTest`、`AuditLogQueueTest`、`AuditLogFilterTest`

**Interfaces:**
- `AuditLogService.record(AuditLog)`：入队，不抛异常。
- `AuditLogService.cleanupBefore(LocalDateTime)`。
- `AuditLogFilter extends OncePerRequestFilter`；`shouldNotFilter` 排除白名单。
- `SensitiveDataMasker.mask(String json) -> String`。

- [ ] **Step 1: 写失败测试**

```java
@Test
void masks_passwords_and_tokens() {
    String out = masker.mask("{\"username\":\"a\",\"password\":\"x\",\"agentToken\":\"t\"}");
    assertTrue(out.contains("\"password\":\"***\""));
    assertTrue(out.contains("\"agentToken\":\"***\""));
    assertTrue(out.contains("\"username\":\"a\""));
}

@Test
void queue_full_does_not_throw() {
    AuditLogQueue q = new AuditLogQueue(1);
    q.offer(log("1"));
    assertDoesNotThrow(() -> q.offer(log("2")));
}

@Test
void filter_skips_agent_and_ping() {
    assertTrue(filter.shouldNotFilter(request("/api/agent/v1/register")));
    assertTrue(filter.shouldNotFilter(request("/api/system/ping")));
    assertFalse(filter.shouldNotFilter(request("/api/server/page")));
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system,opsdeck-web -Dtest='SensitiveDataMaskerTest,AuditLogQueueTest,AuditLogFilterTest' test`
Expected: 编译失败。

- [ ] **Step 3: 实现**

- `AuditLogQueue`：`ArrayBlockingQueue<>(10000)` + 单线程消费者；`offer` 满时打 error 丢弃；`@PreDestroy` 排空。
- `AuditLogFilter`：`ContentCachingRequestWrapper` 读 body；`AuditCodeAdvice` 在 `Result` 返回前把 `code` 写入 request attribute；Filter 组装并 `record`。
- 脱敏：Jackson 递归替换 key；body 截断 4KB。
- 清理任务：`@Scheduled(cron = "0 30 2 * * ?")` 调 `cleanupBefore(now.minusDays(90))`，分批 1 万。
- 登录失败：`AuthController` 在 catch 中设置 `audit.username` 与 `audit.error` 请求属性。

- [ ] **Step 4: 运行确认通过**
Run: 同 Step 2。Expected: 通过。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend/opsdeck-module-system opsdeck-backend/opsdeck-web
git commit -m "feat: 实现全请求操作台账"
```

---

### Task 10: 前端登录、守卫与系统管理页面

**Files:**
- Modify: `opsdeck-ui/package.json`（`sm-crypto`）
- Create: `opsdeck-ui/src/store/auth.js`
- Create: `opsdeck-ui/src/api/auth.js`、`opsdeck-ui/src/api/system.js`
- Create: `opsdeck-ui/src/views/login/LoginView.vue`
- Create: `opsdeck-ui/src/views/system/{UserView,RoleView,PermissionView,DepartmentView,EnvironmentView,AuditView}.vue`
- Create: `opsdeck-ui/src/directives/permission.js`
- Modify: `opsdeck-ui/src/router/index.js`、`opsdeck-ui/src/main.js`、`opsdeck-ui/src/layouts/MainLayout.vue`、`opsdeck-ui/src/api/request.js`

**Interfaces:**
- `useAuthStore`：`user`、`currentScope`、`scopes`、`permissions`、`menus`、`login`、`selectScope`、`switchScope`、`logout`、`hasPerm`。
- 路由守卫：未登录 → `/login`；无 `meta.perm` → `/403`。
- `v-perm="'server:create'"`。

- [ ] **Step 1: 安装依赖并写页面骨架**

Run: `cd opsdeck-ui && npm install sm-crypto`
Expected: `package-lock.json` 更新。

- [ ] **Step 2: 实现登录页与 store**

两步登录：第一步用户名/密码，SM2 加密；第二步根据 `preAuthToken` 展示部门/环境下拉；提交后保存 `me` 并跳转。

- [ ] **Step 3: 实现路由守卫与菜单**

`MainLayout` 菜单由 `authStore.menus` 渲染；页头显示当前部门/环境切换、用户菜单；`request.js` 加 401/403 处理。

- [ ] **Step 4: 实现系统管理页面**

用户（角色多选、授权范围按部门树勾环境）、角色（权限树）、权限（只读树 + 行内编辑）、部门（树表）、环境（左树右表）、台账（筛选 + 表格 + 详情）。

- [ ] **Step 5: 构建验证**

Run: `cd opsdeck-ui && npm run build`
Expected: 构建成功，无编译错误。

- [ ] **Step 6: Commit**

```bash
git add opsdeck-ui
git commit -m "feat: 新增权限管理前端页面与路由守卫"
```

---

### Task 11: 初始化、迁移与端到端验证

**Files:**
- Create: `.../system/auth/AdminBootstrap.java`
- Create: `.../system/permission/PermissionInitializer.java`（Task 5 已有，补 admin 初始化）
- Modify: `opsdeck-web/src/main/resources/application.yml`（会话、SM2 测试密钥、台账）
- Create: `docs/03-数据库/sql/upgrade/20261211-01-permission-management-rollback.sql`
- Test: `AdminBootstrapTest`、`PermissionInitializerTest`

**Interfaces:**
- `AdminBootstrap.run()`：无用户时创建 `admin`，密码取 `opsdeck.auth.bootstrap-password` 或随机打印；绑定 `SUPER_ADMIN` 与 `(1,1)`。
- 配置项：`opsdeck.auth.session.idle-timeout`、`absolute-timeout`、`max-sessions`、`login.max-failures`、`lock-minutes`、`bootstrap-password`、`opsdeck.crypto.sm2-*`、`opsdeck.audit.retain-days`。

- [ ] **Step 1: 写失败测试**

```java
@Test
void bootstraps_admin_when_no_user_exists() {
    when(userMapper.selectCount(any())).thenReturn(0L);
    adminBootstrap.run();
    verify(userMapper).insert(argThat(u -> "admin".equals(u.getUsername()) && u.getMustChangePassword() == 1));
    verify(userRoleMapper).insert(any());
    verify(userScopeMapper).insert(argThat(s -> s.getDepartmentId().equals(1L) && s.getEnvironmentId().equals(1L)));
}
```

- [ ] **Step 2: 运行确认失败**
Run: `cd opsdeck-backend && mvn -pl opsdeck-module-system -Dtest=AdminBootstrapTest test`
Expected: 编译失败。

- [ ] **Step 3: 实现**

- `AdminBootstrap implements ApplicationRunner`，`@Order` 在权限初始化之后。
- `application.yml` 增加配置；SM2 测试密钥对用 BouncyCastle 生成后写入，生产用环境变量覆盖。
- 回滚脚本删除六张业务表的归属列/索引/新表；执行前备份。

- [ ] **Step 4: 启动并端到端验证**

Run:
```bash
cd opsdeck-backend && mvn -q -DskipTests package
java -jar opsdeck-web/target/opsdeck-web.jar > /tmp/opsdeck-auth.log 2>&1 &
cd ../opsdeck-ui && npm run dev > /tmp/opsdeck-ui-auth.log 2>&1 &
```
Expected:
- 未登录 `curl http://127.0.0.1:8080/api/server/page` 返回 401。
- `admin` 登录（SM2 密文）成功；首次登录要求改密。
- 选择/切换上下文；跨范围详情返回 403。
- 台账有记录且敏感字段为 `***`。
- 前端 `npm run build` 成功。

验证后停止两个进程。

- [ ] **Step 5: Commit**

```bash
git add opsdeck-backend opsdeck-ui docs/03-数据库/sql/upgrade/20261211-01-permission-management-rollback.sql
git commit -m "feat: 完成权限管理初始化与迁移验证"
```