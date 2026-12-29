# opsdeck-agent

> **状态**：设计已定为「常驻 HTTP 服务（默认 9781）、平台主动调用」，见技术设计 ADR-005 与 7.2。当前代码仍是拉模式，本文件按目标设计描述，代码改造完成后无需再改。

OpsDeck 的 Agent 程序，装在被管服务器上。启动后向平台注册，之后常驻监听一个 HTTP 端口，平台按需调用它：探活、取指标、执行白名单操作、接收 jar。没有任务队列，也不主动轮询——调用是一次同步请求，结果当场返回。

独立 Maven 工程，不继承平台父 pom：不依赖 Spring，产物是单个 `agent.jar`，由 `build.sh` 与 jlink 裁剪出的运行时一起打成 Linux 安装包。

## 为什么是 Java + jlink

平台侧已经用 Java 21，Agent 复用同一套语言与工具链，部署逻辑（进程管理、文件操作、MD5）能与平台侧共用思路。但目标机上不能假定有 JDK，所以把运行时裁出来一起发：

- 只带 9 个模块（`java.base`、`java.desktop`、`java.logging`、`java.management`、`jdk.management`、`java.net.http`、`java.sql`、`jdk.crypto.ec`、`jdk.unsupported`），压缩后约 40 MB。
- 在 `maven:3.9-eclipse-temurin-21` 容器里构建，产物面向 glibc 2.17，CentOS 7、麒麟、统信都能跑。
- jlink 不能交叉构建，x64 与 arm64 各出一包。

## 构建

需要 Docker（`build.sh` 内部起容器跑 Maven 与 jlink）：

```bash
./build.sh          # x64 + arm64 都打
./build.sh x64
./build.sh arm64
```

产物：

```
dist/opsdeck-agent-1.0.0-linux-x64.tar.gz
dist/opsdeck-agent-1.0.0-linux-arm64.tar.gz
```

同时自动复制一份到平台分发目录 `../.run/.work/agent/`（可用 `OUT_AGENT_DIR` 覆盖）。平台从该目录取包分发给目标机。

包结构：

```
opsdeck-agent-1.0.0-linux-x64/
├── agent.jar
├── runtime/                 jlink 裁剪的运行时
├── bin/agent.sh             前台启动（非 systemd 环境用）
├── agent.properties.example 配置样例
└── install.sh               平台侧下发的一键安装脚本，包里不含此文件
```

> 安装入口是平台提供的脚本，不需要手工解包：
> `curl -fsSL http://{平台}/api/agent/v1/install.sh | sh -s -- --server http://{平台} --code {注册码}`
> 它按服务器的 `cpu_arch` 选包、解到 `/opt/opsdeck-agent`、写 `opsdeck-agent.service` 并启动。

## 配置

`agent.properties`：

| 配置项 | 说明 |
|---|---|
| `opsdeck.agent.server` | 平台地址，不带结尾斜杠 |
| `opsdeck.agent.code` | 注册码，平台「服务器 - 生成注册码」产生，一次性有效 |
| `opsdeck.agent.port` | 监听端口，默认 9781；改端口要同步改服务器记录里的接入端口 |
| `opsdeck.agent.allowIps` | 可选，允许调用本机的来源 IP（逗号分隔），留空表示不限制；建议只填平台地址 |
| `opsdeck.agent.allowRoots` | 可选，`/files` 与文件任务允许的根目录（逗号分隔）；留空表示接受任意不含 `..` 的绝对路径 |
| `opsdeck.agent.workDir` | 工作目录，存 `agent.state`（注册后保存 agentId 与令牌） |

注册成功后 `agent.state` 落盘，之后启动不再需要注册码；重复注册会覆盖旧身份。

**端口必须对平台放行**：平台注册时做可达性校验，不通时安装引导页直接给「端口不可达」与排查建议（防火墙、安全组、SELinux）。这是 Agent 模式相对 SSH 新增的一条硬依赖，也是它唯一的部署前置条件。

## 对外接口

平台调 Agent 的四个路由，全部绑在 `0.0.0.0:{port}`，都要求 `X-Agent-Token`（常量时间比较，不等直接 401）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/healthz` | 返回版本、启动时间、端口，不采集指标，200ms 内返回 |
| GET | `/metrics` | 读 `/proc` 算 CPU、内存、磁盘、负载、网络 |
| POST | `/exec` | 按 `type` 白名单执行，未知类型直接 400 |
| PUT | `/files?path=` | 流式写盘，路径必须在允许的根目录下，拒绝 `..` 穿越 |

不放 Web 框架：只有四个固定路由，用 JDK 自带的 `com.sun.net.httpserver` 足够，引入 Spring Boot 会把 40MB 的包撑到 80MB 以上。

## 类型白名单

`/exec` 平台只传以下白名单 `type`，Agent 侧是 `switch` 分支而非命令拼接，未登记的 type 直接拒绝——这是「不执行任意命令」的技术落点，见技术设计第十章。

| 类型 | 用途 |
|---|---|
| `PROC_CHECK` | 检查进程存活，返回 pid 与命令行 |
| `PROC_STOP` | 停止进程，先 SIGTERM 后 SIGKILL |
| `PROC_START` | 以脱离父进程的方式拉起 |
| `JDK_SCAN` | 扫描 JDK 并解析版本 |
| `LOG_TAIL` | 取日志尾部 |
| `PORT_CHECK` | 探测端口占用 |
| `DIR_TEST` | 建目录并验证可写 |
| `DISK_FREE` | 查询路径所在文件系统剩余空间 |
| `FILE_WRITE` | 写启动脚本、环境变量脚本 |
| `FILE_COPY` | 备份、恢复、替换 `app.jar` |
| `FILE_MD5` | 计算 MD5，传输后校验 |
| `DIR_LIST` | 列出目录下的直接子项（选择实例安装目录） |
| `DIR_CREATE` | 新建单层文件夹（选择实例安装目录） |
| `FILE_DOWNLOAD` | 已废弃：平台推送改为 `PUT /files`，保留枚举待代码清理 |

## 代码结构

现有代码是拉模式留下的，改造时不动业务逻辑，只换承载方式：

| 现有类 | 作用 | 改造后 |
|---|---|---|
| `AgentMain` | 注册、心跳、长轮询主循环 | 只保留注册与启动 HTTP 服务，去掉轮询与心跳 |
| `PlatformClient` | 注册、轮询、回传（HttpClient） | 只保留注册与 announce |
| `TaskRunner` | 按类型分发任务，统一异常与超时 | 变成 `/exec` 的 `switch` 分支，逻辑原样复用 |
| `AgentConfig` / `AgentState` | 配置解析、agentId 与令牌持久化 | 已增加 `port`、`allowIps`、`allowRoots`；`AgentState` 只保留 agentId/token |
| `ProcessManager` / `FileOps` / `JdkScanner` / `MetricsCollector` / `HostInfo` | 进程、文件、扫描、采集、主机信息 | 不变，被四个路由直接调用 |
| — | — | 新增 `AgentHttpServer`：起 `HttpServer`、挂四个路由、校验 token 与来源 IP |

几个实现上的取舍：

- **存活检查用 `ProcessHandle` 而不是 `/proc`**：目标机可能是非 Linux（本地开发在 macOS 上验证），`ProcessHandle.info().commandLine()` 跨平台可用。
- **指标采集 `/proc` 优先、MXBean 兜底**：Linux 上读 `/proc/stat`、`/proc/meminfo`、`/proc/loadavg` 更贴近真实；读不到时退到 `OperatingSystemMXBean`，此时负载等字段写 NULL 而不是 0。
- **磁盘空间逐级向上找父目录**：部署目标是 `/data/services/svc/8080` 这种尚未创建的路径，直接 `df` 会失败，需向上找到第一个存在的祖先再查。
- **日志走 stdout**：不自己滚文件，交给 systemd journal，避免磁盘写满拖垮宿主机。
- **令牌比较用常量时间**：避免按字节比较泄露长度与前缀，虽然内网风险有限，但实现成本是一行。
