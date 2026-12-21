# OpsDeck 微服务运维管理平台

一套面向内网 Java 服务的运维平台：把「服务器 → 服务 → 版本 → 实例」管起来，支持多实例部署、启停重启、日志查看、版本回滚与指标监控。被管机器可以是 SSH 直连（密码或密钥），也可以装 Agent 由平台直连调用。

一期范围：单实例部署、无登录体系（单用户）、MySQL 单库、不下发任意命令。

## 目录

仓库按「可独立构建交付的工程」划分，三个工程之间没有 Maven 聚合关系，也不共享代码，改动其中一个不需要重新构建另外两个。

```
opsdeck/
├── docs/              文档，按用途分级（索引见 docs/README.md）
├── opsdeck-backend/   后端平台：Spring Boot 3.5 + Java 21，Maven 多模块
├── opsdeck-agent/     Agent：Java 21 单 jar，jlink 自带运行时，无 Spring 依赖
└── opsdeck-ui/        前端：Vue 3 + Element Plus + Vite
```

## 三个工程

### opsdeck-backend 后端平台

| 项 | 内容 |
|---|---|
| 技术栈 | Spring Boot 3.5.16 / Java 21 / MyBatis-Plus / MySQL 8 / Redis / Apache MINA SSHD |
| 构建 | `mvn clean package -DskipTests` |
| 产物 | `opsdeck-web/target/opsdeck-web.jar` |
| 端口 | 8080（默认只监听 127.0.0.1，由 Nginx 对外） |

模块：按功能域拆，业务模块只做到 Service 层，接口统一放在总项目模块。

| 模块 | 职责 | 是否含 Controller |
|---|---|---|
| `opsdeck-common` | 统一返回、异常、MyBatis-Plus 配置、加解密、路径与命令校验 | 否 |
| `opsdeck-module-server` | 服务器功能模块：服务器管理、JDK 扫描、指标采集、Agent 接入与探活 | 否 |
| `opsdeck-module-app` | 服务管理功能模块：服务定义、版本、实例、部署编排、发布记录、看板 | 否 |
| `opsdeck-web` | 总项目模块：11 个 Controller、启动类、`application.yml`、打包 | 是 |

依赖方向单向：`opsdeck-web → opsdeck-module-app → opsdeck-module-server → opsdeck-common`。业务模块不反向依赖接口层。

### opsdeck-agent Agent

| 项 | 内容 |
|---|---|
| 技术栈 | Java 21 + Jackson，手写 `HttpServer`，无框架 |
| 构建 | `./build.sh x64` 或 `./build.sh arm64`（docker + jlink，需在有 Docker 的机器上跑） |
| 产物 | `opsdeck-agent-{版本}-linux-{arch}.tar.gz`，含自带运行时与 `install.sh` |
| 运行方式 | 常驻 HTTP 服务（默认 9781），平台主动调用：查进程、启停进程、收文件、扫描 JDK、取日志等 12 种 |

Agent 不继承平台父 pom，产物与目标机上的 JDK 无关（自带 jlink 裁剪的运行时），最低支持 CentOS 7（GLIBC 2.17）。

### opsdeck-ui 前端

| 项 | 内容 |
|---|---|
| 技术栈 | Vue 3 + Element Plus + ECharts + Vite |
| 开发 | `npm install && npm run dev`（5173，`/api` 代理到 8080） |
| 构建 | `npm run build` → `dist/`，由 Nginx 托管 |

## 快速启动

### 1. 建库

```bash
mysql -uroot -p < docs/03-数据库/sql/omp_schema.sql
mysql -uroot -p omp < docs/03-数据库/sql/omp_schema_verify.sql   # 校验表结构
# 说明：数据库名 omp 与表前缀 omp_ 为兼容存量库保留，未随项目更名修改
```

### 2. 启动后端

敏感配置一律走环境变量，不写进 `application.yml`：

```bash
export OPSDECK_DB_URL='jdbc:mysql://127.0.0.1:3306/omp?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai'
export OPSDECK_DB_USER=root
export OPSDECK_DB_PASSWORD=******
export OPSDECK_REDIS_HOST=127.0.0.1
export OPSDECK_CRYPTO_KEY='至少16个字符的密钥'   # 主密钥：经 SM3 派生 SM4 密钥，设置后不可更改
export OPSDECK_SM2_PRIVATE_KEY='64位十六进制私钥' # 可选：不解密前端口令时每次启动随机生成
# export OPSDECK_SM2_PUBLIC_KEY='04开头的130位十六进制公钥'  # 可选，留空由私钥推导
# 旧的 OMP_* 环境变量仍兼容读取，新部署请使用 OPSDECK_*。

java -jar opsdeck-backend/opsdeck-web/target/opsdeck-web.jar
```

口令在链路上全部走国密：浏览器用平台下发的 **SM2** 公钥加密 → 平台私钥解密 → **SM4** 加密落库；Agent 令牌同样存 SM4 密文（平台要带它去调 Agent，摘要不可还原），注册码只存 SM3 摘要。细节见设计文档 ADR-009。

### 3. 启动前端

```bash
cd opsdeck-ui && npm install && npm run dev
# 打开 http://127.0.0.1:5173
```

### 4. 接入一台机器

- **SSH 方式**：服务器页面新增，填 IP、端口、用户名与密码/私钥即可。
- **Agent 方式**：新增服务器时选 `AGENT`，生成一次性注册码；把页面给出的一行命令贴到目标机上执行即可（脚本按 `cpu_arch` 拉对应架构的包，解到 `/opt/opsdeck-agent`，写 systemd 服务并启动）：

  ```bash
  curl -fsSL http://{平台地址}/api/agent/v1/install.sh | sh -s -- \
    --server http://{平台地址} --code {注册码}
  ```

  安装后平台侧状态变为在线。手工调试可用包内 `bin/agent.sh` 前台运行，配置见 `agent.properties.example`。

部署前必须给服务器配置**实例安装目录**（绝对路径），为空时该服务器不可部署。

## 文档

| 文档 | 内容 |
|---|---|
| [docs/README.md](docs/README.md) | 文档索引与维护规则 |
| [01-需求/一期PRD.md](docs/01-需求/微服务运维管理平台一期PRD.md) | 功能清单、操作路径、验收标准 |
| [02-设计/技术设计文档.md](docs/02-设计/微服务运维管理平台-技术设计文档.md) | 架构决策、模块划分、关键流程、接口、前端设计 |
| [03-数据库/数据库表设计.md](docs/03-数据库/数据库表设计.md) | 10 张表的字段、索引、枚举、容量与变更规范 |

## 约定

- **表结构只有一个出处**：`docs/03-数据库/数据库表设计.md`，改表走 `sql/upgrade/` 增量脚本，不重跑主脚本。
- **凭证只走国密**：口令传输用 SM2、落库用 SM4-GCM（密钥经 SM3 派生）；Agent 令牌存 SM4 密文，注册码存 SM3 摘要。
- **Agent 只执行白名单操作**：`/exec` 的 `type` 固定 12 种，平台不下发任意命令，Agent 侧拒绝未登记类型。
- **接口 ID 一律字符串**：雪花 ID 为 19 位，超出 JavaScript 安全整数范围，序列化时统一转字符串。
