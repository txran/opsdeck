# opsdeck-ui 前端

OpsDeck 的 Web 界面：服务器、服务与实例、部署任务、发布记录、看板。

独立 npm 工程，只通过 HTTP 调后端接口，不依赖后端构建产物。

## 技术栈

| 项 | 选择 |
|---|---|
| 框架 | Vue 3（`<script setup>`，JavaScript，非 TS） |
| 组件库 | Element Plus（按需引入） |
| 图表 | ECharts（按需引入 `line` / `gauge` 与必要组件） |
| 构建 | Vite |
| 请求 | Axios，统一封装在 `src/api/request.js` |
| 国密 | `sm-crypto`（只用到 SM2，口令提交前加密，见 `src/utils/sm2.js`） |

## 开发与构建

```bash
npm install
npm run dev      # http://127.0.0.1:5173，/api 代理到 127.0.0.1:8080
npm run build    # 产出 dist/，由 Nginx 托管
```

开发态走 Vite 代理，与生产同源，前后端都不配跨域。生产部署见 `nginx.conf.example`：`dist` 静态托管 + `/api` 反代到 `127.0.0.1:8080`。

## 目录

```
src/
├── api/            按模块的接口封装，一个文件对应后端一个模块
│   ├── request.js   axios 实例、统一错误提示、Result 拆包
│   ├── server.js    服务器、JDK、指标、注册码、Agent 包
│   ├── service.js   服务定义（对应 `/api/service`）
│   ├── service.js   服务定义（对应 `/api/service`，接口函数已改名 pageServices 等）
│   ├── version.js   版本库上传、列表、启禁用、清理文件、下载（对应 `/api/service/version`）
│   ├── instance.js  实例（启停、重启、日志、纳管、回滚）
│   ├── deploy.js    部署任务与任务项
│   ├── dashboard.js 看板
│   └── system.js    自检、SM2 公钥、系统设置
├── components/     通用组件（状态标签、日志面板、指标卡等）
├── composables/    组合式逻辑（轮询、分页、表格选择）
├── constants/      状态码到文案与颜色的映射，与后端枚举一一对应
├── layouts/        整体布局：侧边菜单、面包屑
├── router/         路由表
├── styles/         全局样式与主题变量（强调色朱红 #FF6B45）
├── utils/          sm2.js（取公钥 + 口令传输加密）
└── views/
    ├── dashboard/  看板：概览卡片 + 服务器指标
    ├── server/     服务器列表、服务器详情（实例 / JDK / 指标 / Agent 安装）
    ├── app/        服务列表、服务详情（实例 / 版本 / 发布记录）、服务表单
    ├── instance/   实例表格与实例总览视角
    └── deploy/     部署任务列表、发起部署、任务详情（步骤日志）
```

## 信息架构

实例不是一级菜单。**服务是主体，实例是服务的下钻**：

| 路由 | 页面 | 说明 |
|---|---|---|
| `/dashboard` | 看板 | 概览与指标 |
| `/servers` | 服务器列表 | — |
| `/servers/:id` | 服务器详情 | 默认落在「实例」，另有 JDK、指标、Agent 安装 |
| `/apps` | 服务列表 | `?view=instances` 切换为实例总览视角 |
| `/apps/:id` | 服务详情 | 默认落在「实例」，另有版本、发布记录 |
| `/instances/:id` | 实例详情 | 状态、进程、启动配置、日志、回滚 |
| `/apps/:id/deploy` | 新建部署 | 弹窗页，可带 `?versionId=` 预选版本 |
| `/settings` | 系统设置 | 采集开关、间隔、保留天数、探活间隔 |
| `/instances` | — | 永久重定向到 `/apps?view=instances`，兼容旧链接 |
| `/deploy-tasks` | 部署任务列表 | — |
| `/deploy-tasks/:id` | 任务详情 | 逐实例的步骤日志 |

从服务器也能进到同一批实例（按 `serverId` 过滤），两个入口指向同一份数据，只是视角不同。

## 关键约定

| 约定 | 做法 | 原因 |
|---|---|---|
| 接口路径 | 固定路径 + query 参数，不在 URL 里拼 ID（如 `/api/service/version/page?serviceId=...`） | 后端日志里一条调用就是一串固定字符，排障时直接按路径搜；带 ID 的 URL 每条都不同，只能正则模糊匹配 |
| ID 一律当字符串 | 不 `parseInt`、不参与数值运算 | 雪花 ID 19 位，`Number` 会丢精度导致接口 404 |
| 状态展示 | 走 `constants/` 的映射，颜色与后端枚举同名 | 新增枚举只在常量表加一行 |
| 进度刷新 | 轮询，不用 WebSocket/SSE | 部署进度几秒级，轮询足够；少一条长连接要维护 |
| 错误提示 | `request.js` 统一弹出后端 `message` | 避免每个页面重复写 catch |
| 时间展示 | 后端返回 `yyyy-MM-dd HH:mm:ss`，前端只格式化不解析时区 | 平台与目标机同在内网，统一按服务器本地时间 |

## 约定与排障

- **页面白屏 / 接口 404**：先看 ID 是否被当成数字处理，再确认 Vite 代理目标端口与后端一致。
- **图表不显示**：ECharts 按需引入，新增图表类型要在引入处补 `use()` 注册。
- **`el-tab-pane` 的 label 不解析插值**：需要动态文字时用 `<template #label>`。
