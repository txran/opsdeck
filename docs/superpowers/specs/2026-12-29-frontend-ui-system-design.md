# OpsDeck 前端统一 UI 体系设计

- 日期：2026-12-29
- 状态：待评审
- 范围：`opsdeck-ui` 前端工程（Vue 3 + Vite + Element Plus）

## 1. 背景与目标

当前 `opsdeck-ui` 有 26 个页面视图，页面各自拼 `el-container` / `el-card` / `el-table` / `el-dialog`：
14 个页面复制 `.toolbar`，11 个页面各写 `el-dialog`，26 个页面各带一份 `<style scoped>`，
颜色值散落在各页（`#909399` 出现 30 处、`#f56c6c`、`#1f2d3d` 等）。后续还有 20 多个新页面要开发，
如果继续按现在的方式写，重复和视觉不一致会继续放大。

参考对象 ASTS 前端（`asts-frontend`）的“体系感”来自：ProLayout 布局壳、ProTable/ProForm 封装、
`theme.ts` 单源设计 token、公共组件层（PageContainer / SearchFormCard / EnumTag 等）和统一的路由/权限约定。
这些能力在 Vue 3 + Element Plus 上同样可以自建。

本设计的目标：

1. **开发规范**：新页面只做“填空”，列表页、表单弹窗、详情页都有统一模板和公共组件，不再复制交互代码。
2. **视觉统一**：全站一套设计 token（颜色、圆角、间距、字号、阴影）和一个布局壳；页面视觉风格一致，
   整体更扁平、圆润。

## 2. 非目标与约束

非目标：

- 不更换 UI 组件库，不迁移到 React/Umi，不引入整套中后台框架（如 vben）。
- 本阶段不引入 TypeScript，保持 JavaScript；不重写业务逻辑、接口契约和权限模型。
- 不做暗色主题切换（浅色内容区 + 深色侧栏即最终形态；token 设计预留扩展位）。
- 不做页面级列设置、密度切换等 ProTable 高级能力。

约束：

- Vue 3 + Vite + Element Plus + Pinia + Vue Router 现有技术栈不变。
- 后端接口、部门/环境双令牌与权限码机制不变。
- 已有测试与构建命令不变：`mvn -q -f opsdeck-backend/pom.xml clean test`、`cd opsdeck-ui && npm run build`。
- 运行测试后必须结束进程；提交信息使用中文。

## 3. 方案选择

| 方案 | 内容 | 结论 |
|---|---|---|
| **A. 保留 Element Plus，自建 OpsDeck Pro 层** | 设计 token + 布局壳 + PageContainer / QueryTable / FormDialog / ContentCard 等 + ESLint/Prettier + 规范文档 | **采纳** |
| B. 换 Ant Design Vue 4 + 自建 Pro 层 | 视觉更接近 ASTS，但 26 页模板全部重写、无官方 ProComponents，约多花 1～2 周 | 不采纳 |
| C. vue-vben-admin / Arco Design Pro Vue 底座 | 体系最全，但对 26 页项目偏重，权限模型要适配 | 不采纳 |
| D. 迁 React + Umi + antd + ProComponents | 与 ASTS 同栈，但语言框架全换，成本最高 | 不采纳 |

选择 A 的理由：用户的核心诉求是开发规范和视觉统一，不要求复刻 antd 风格。视觉统一的关键在 token 和页面骨架，
换库不能自动解决；A 不重写现有业务代码，公共组件的 API 设计以后若换库也能复用。

## 4. 设计

### 4.1 视觉规范与设计 token

新增 `src/styles/tokens.css`（变量单源）和 `src/styles/theme.css`（Element Plus 变量覆盖 + 全局组件微调）。
**页面和组件里禁止再写死颜色、圆角、间距字面量**，统一引用 token / Element Plus 变量。

颜色（浅色内容区 + 深色侧栏，扁平圆润）：

| token | 值 | 用途 |
|---|---|---|
| `--od-color-primary` | `#2563EB` | 主色（hover `#3B82F6`，active `#1D4ED8`，浅底 `#EFF6FF`） |
| `--od-color-success` | `#16A34A` | 成功（浅底 `#F0FDF4`） |
| `--od-color-warning` | `#D97706` | 警告（浅底 `#FFFBEB`） |
| `--od-color-danger` | `#DC2626` | 危险（浅底 `#FEF2F2`） |
| `--od-color-info` | `#64748B` | 中性信息（浅底 `#F1F5F9`） |
| `--od-bg-page` | `#F5F7FB` | 页面底色 |
| `--od-bg-card` | `#FFFFFF` | 卡片/内容底 |
| `--od-bg-subtle` | `#F8FAFC` | 表头、次级底 |
| `--od-border-color` | `#E5E9F2` | 边框/分割线 |
| `--od-text-primary` | `#1E293B` | 主文字 |
| `--od-text-secondary` | `#64748B` | 次文字 |
| `--od-text-muted` | `#94A3B8` | 弱文字/占位 |
| `--od-sidebar-bg` | `#0F172A` | 侧栏底 |
| `--od-sidebar-text` | `#CBD5E1` | 侧栏文字 |
| `--od-sidebar-active-bg` | `#2563EB` | 侧栏选中底 |

圆角、阴影、间距、字号：

| token | 值 |
|---|---|
| `--od-radius-sm` / `md` / `lg` / `xl` | `6px` / `8px` / `14px` / `16px`（卡片 14px、弹窗 16px、按钮和输入框 8px、标签 6px） |
| `--od-shadow-card` | `0 1px 2px rgba(15, 23, 42, 0.04)` |
| `--od-shadow-overlay` | `0 12px 32px rgba(15, 23, 42, 0.12)` |
| `--od-space-1` ～ `--od-space-6` | `4 / 8 / 12 / 16 / 20 / 24 / 32px` |
| 字号 | `12 / 13 / 14 / 16 / 20 / 24px`；页面标题 20px/600，卡片标题 15px/600，正文 14px |

Element Plus 覆盖（`theme.css`）：

- 覆盖 `--el-color-primary` 及 light/dark 变体、`--el-color-success/warning/danger/info` 及浅底变体；
- `--el-border-radius-base: 8px`、`--el-border-radius-small: 6px`、`--el-border-radius-round: 999px`；
- 弹窗、卡片、下拉、按钮统一扁平圆角：主按钮无渐变、卡片仅细边框 + 极轻阴影；
- 表格：去掉竖向边框（默认 `border` 不用），表头浅底 `--od-bg-subtle`、行分割线 `--od-border-color`、
  行 hover `--od-bg-subtle`；页面里仍用 `el-table` 但统一通过 QueryTable 或全局样式使用；
- 标签（Tag）：软底色、无边框、6px 圆角（`StatusTag` 统一呈现）；
- 输入框/下拉/日期选择器高度统一 32px，圆角 8px。

### 4.2 布局壳

重做 `src/layouts/MainLayout.vue`：

- 侧栏宽 224px，底色 `--od-sidebar-bg`；品牌区高 56px，显示 OpsDeck 标识与名称；
- 菜单项高 40px、左右缩进、圆角 8px、项间距 4px；hover 半透明白底，选中项实心 `--od-sidebar-active-bg` 白字；
- 顶栏高 56px、白底、底部 1px 边框；左侧不放页面标题（标题归 PageContainer，避免重复），
  右侧保留部门/环境切换和用户下拉（修改密码、退出登录）；
- 内容区底色 `--od-bg-page`，内边距 24px，溢出滚动由内容区承担。

### 4.3 公共组件层

放在 `src/components/`，只封高频组件：

**`PageContainer.vue`** — 页面骨架

- props：`title`（默认取 `route.meta.title`）、`description`（可选副标题）；
- slots：`extra`（页头右侧操作区）、默认 slot（页面内容）；
- 渲染：标题 20px/600 + 描述 13px 次文字 + 右侧操作区，下方为页面内容；下边距 16px。

**`ContentCard.vue`** — 内容卡片

- props：`title`（可选）、`padding`（默认 20px）；
- slots：`extra`（卡片右上角操作）、默认 slot；
- 样式：白底、圆角 14px、1px `--od-border-color` 边框、`--od-shadow-card` 阴影、无重边框。
  详情页各区块、看板模块统一用它包裹。

**`QueryTable.vue`** — 列表页标准结构

- props：
  - `columns`：列配置数组，项含 `prop`、`label`、`width`、`minWidth`、`align`、`fixed`、`formatter`、
    `showOverflowTooltip`（默认 true）；
  - `fetch`：`async ({ pageNum, pageSize, ...query }) => ({ list, total })`；
  - `query`：页面传入的响应式查询条件对象（QueryTable 不持有筛选字段状态，只透传）；
  - `rowKey`（默认 `id`）、`selectable`（默认 false）、`pageSizes`（默认 `[10, 20, 50, 100]`）、
    `defaultPageSize`（默认 20）；
  - `embedded`：默认 false；为 true 时不渲染外层 `ContentCard`（只渲染查询区/工具栏/表格/分页），
    用于嵌在父页面 Tab 或卡片里的列表（如 `AppCenterView` 里的应用/实例列表）；
- slots：
  - `header`：卡片顶部区域（如 `el-tabs` 切换不同数据集/列），渲染在查询区上方；
  - `search`：查询字段，slot props 为 `{ query, search, reset }`；QueryTable 渲染在卡片顶部的查询区，
    自动带「重置」「查询」按钮（查询区采用响应式栅格：宽屏 3 列、中屏 2 列、窄屏 1 列，字段标签宽 84px）；
  - `toolbar`：表格上方工具栏（新增、导出等操作按钮），slot props 为
    `{ query, search, reset, reload, selectedRows }`；
  - 列自定义：`#[prop]` 命名插槽，参数为 `{ row, index }`；
  - `empty`：空态（默认 `el-empty`）；
- 行为：自带分页（`total / sizes / prev / pager / next / jumper`）、loading、列固定、斑马纹关闭、
  横向滚动；返回结果为空时显示空态；提供 `reload()`（保持当前页）、`search()`（回到第 1 页重查）、
  `reset()`（清空 `query` 字段后重查，由 QueryTable 把 `query` 的键重置为空/未选）；
- 勾选：`selectable` 为 true 时渲染勾选列，`row-key` 用于勾选行标识；勾选变化派发
  `selection-change` 事件（参数为当前选中行数组），同时通过 toolbar 插槽的 `selectedRows` 暴露，
  供批量操作（如实例批量启停）使用；
- 结构：单个 `ContentCard` 内分区——header → 查询区（有 `search` 插槽时显示，底部分割线）→ 工具栏 →
  表格 → 分页；不再要求页面手写 `.toolbar` / `.pagination`。

**`FormDialog.vue`** — 表单弹窗

- props：`modelValue`（v-model 显隐）、`title`、`width`（预设 `sm` 480 / `md` 560 / `lg` 760，
  也接受数字，默认 `md`）、`submit`（必填，异步提交函数）、`formRef`（可选，传入时提交前自动校验）；
- slots：默认 slot（表单内容）、`footer-extra`（底部左侧附加按钮）；
- 行为：底部统一「取消」「确定」按钮；确定带 loading，提交成功（resolve）后关闭并派发 `submitted`，
  失败（reject 或校验不通过）保持打开；关闭时销毁内容（`destroy-on-close`），简单表单无需手写重置逻辑
  （需要保留状态的场景用页面自己的 key 控制）。

**`StatusTag.vue`**（改造现有）

- 保持 `map` / `value` props 和 `constants/status.js` 用法不变；
- 呈现改为软底色 + 圆角 6px + 无边框的 pill 标签，颜色走语义 token。

**`StatCard.vue`** — 看板/详情页指标卡

- props：`label`、`value`、`unit`、`icon`、`tone`（`primary / success / warning / danger / info`）；
- slots：默认 slot 可放补充说明；白底圆角卡片，数值 24px/600。

详情页、看板页的标准结构：

- 详情页：`PageContainer`（标题 + 操作区）+ 多个 `ContentCard`（信息区/表格区/日志区）；
- 看板页：`PageContainer` + `StatCard` 栅格 + `ContentCard` 包裹图表/列表；
- 嵌入在父页面 Tab/卡片内的列表（`AppListView`、`InstanceListView`，它们不是独立路由）：
  不套 `PageContainer`，直接用 `embedded` 模式的 `QueryTable`，避免卡片套卡片和重复页头；
- 页面顶部有 Tab 切换数据集（如 `ServerListView` 的运行节点/制品库）：Tab 放 `QueryTable` 的
  `header` 插槽，不拆路由。

### 4.4 页面模板与开发约定

新增 `docs/02-设计/前端开发规范.md`，内容包括：

1. **页面结构模板**：
   - 列表页：`PageContainer` → `QueryTable`（`#search` + `#toolbar` + columns）；
   - 表单弹窗：`FormDialog` + `el-form`（`:model` + `:rules`），提交函数走现有 `api/*.js`；
   - 详情页：`PageContainer` + `ContentCard` 分区；
   - 看板页：`PageContainer` + `StatCard` + `ContentCard`。
2. **样式约定**：禁止页面内写死颜色、圆角、间距；页面 scoped 样式只允许布局类调整；用 token / 公共组件。
3. **状态常量**：所有枚举状态加到 `constants/status.js`，用 `StatusTag` 展示。
4. **路由与权限**：新页面在 `router/index.js` 注册并写 `meta.title` / `meta.perm`，同时在后端权限/菜单中
   配置对应权限码；页面内按钮权限继续用 `v-perm` 指令。
5. **API**：新增接口按域放到 `src/api/*.js`，复用统一 `request`；不在组件里直接调 axios。
6. **新增页面 checklist**：路由、权限码、查询/空态/loading、错误提示、刷新/返回行为、样式检查。

### 4.5 工具链

- 引入 ESLint 9（flat config，`eslint-plugin-vue` recommended）+ Prettier，`package.json` 增加
  `lint` / `format` 脚本；
- 规则只覆盖基础问题（未使用变量、vue 语法、格式），不做重规则；
- `npm run lint` 覆盖 `src` 全目录并按能通过的基线配置（存量文件有真实错误在第一批顺手修复）；
  格式化（Prettier）先对新增/改动的公共组件与样板页生效，存量页面随迁移批次逐步格式化。

### 4.6 迁移节奏

本设计的实施计划只覆盖**第一批（基础层 + 样板）**；第一批经人工确认视觉和结构后，再单独出第二批迁移计划。

过渡期约定：新 token / 全局样式 / 新布局壳第一批即全局生效，未迁移页面会短暂出现新旧视觉混用，
这是可接受的过渡状态；新布局的内容区已统一提供 24px 内边距，`index.css` 中旧的 `.page` 内边距规则
同步清掉，避免未迁移页面出现双层 padding。验收标准中的“无硬编码颜色”按已迁移页面计算。

1. **第一批（基础层 + 样板）**：
   - token、Element Plus 主题覆盖、`MainLayout` 重做；
   - `PageContainer`、`ContentCard`、`QueryTable`、`FormDialog`、`StatCard`、`StatusTag` 改造；
   - 选 2 个样板页改造：**服务器列表**（`ServerListView.vue`，QueryTable 样板）和
     **服务器表单弹窗**（`ServerFormDialog.vue`，FormDialog 样板）。
2. **确认**：在 5173 启动前端（后端 18080）查看样板页，确认视觉和结构后再继续。
3. **第二批（存量迁移）**：按业务域分批把其余列表/弹窗/详情页替换为公共组件；
   只改模板和样式，不动业务逻辑与接口调用。
4. **第三批（规范收口）**：补充前端开发规范文档，新页面一律使用公共组件和 token。

## 5. 文件结构变化

新增：

```
opsdeck-ui/src/styles/tokens.css        # 设计 token 单源
opsdeck-ui/src/styles/theme.css         # Element Plus 变量覆盖与全局组件样式
opsdeck-ui/src/components/PageContainer.vue
opsdeck-ui/src/components/ContentCard.vue
opsdeck-ui/src/components/QueryTable.vue
opsdeck-ui/src/components/FormDialog.vue
opsdeck-ui/src/components/StatCard.vue
opsdeck-ui/eslint.config.js / .prettierrc
docs/02-设计/前端开发规范.md
```

修改：

```
opsdeck-ui/src/main.js                  # 引入 tokens.css / theme.css
opsdeck-ui/src/styles/index.css         # 只保留全局 reset 与工具类
opsdeck-ui/src/layouts/MainLayout.vue   # 重做布局壳
opsdeck-ui/src/components/StatusTag.vue # 软底色 pill 样式
opsdeck-ui/src/views/...                # 分批迁移
opsdeck-ui/package.json                 # 增加 lint/format 脚本与 devDependencies
```

## 6. 验收标准

- 新页面按模板可只写 `columns`、`fetch`、`query` 与少量插槽完成标准列表页，不写分页/工具栏/loading 重复代码。
- 全站颜色、圆角、间距来自 token；已迁移的 `views/` 中不再有硬编码颜色值。
- JS 侧（ECharts 等）需要颜色时，通过 `src/utils/theme.js` 的 `readToken(name)` 读取
  `getComputedStyle(document.documentElement)` 上的 CSS 变量，CSS token 仍是唯一颜色来源，不另建 JS 调色板。
- 样板页（服务器列表、服务器表单）与布局壳视觉一致：白卡片、圆角、扁平主按钮、深色侧栏、统一页头。
- `npm run build` 通过、`npm run lint` 通过；后端全量测试保持通过。
- 迁移后的页面功能与权限行为不变（查询、分页、增删改、按钮权限、部门/环境切换）。

## 7. 留给构建者的决定

- `QueryTable` 内部 `determine` 的细节（例如列插槽参数格式、透传 `el-table` 属性方式、排序参数透传）由实现时确定。
- `FormDialog` 的 `submit` 失败时错误提示由现有 request 拦截器弹出，组件不重复弹错。
- 是否需要为「新增页面」提供命令行脚手架（如 `npm run new:page`）本阶段不做，先以文档模板为准。
