# OpsDeck 前端统一 UI 体系第一批 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为 `opsdeck-ui` 建立设计 token、统一布局壳、6 个公共组件、ESLint/Prettier/测试工具链，并用服务器列表与服务器表单弹窗两个样板页验证。

**Architecture:** 保留 Vue 3 + Vite + Element Plus，新增 `styles/tokens.css` 作为视觉单源、`styles/theme.css` 覆盖 Element Plus 变量；新增 `PageContainer` / `ContentCard` / `QueryTable` / `FormDialog` / `StatCard` 并改造 `StatusTag`；迁移 `ServerListView` 和 `ServerFormDialog` 作为样板。业务逻辑、接口与权限模型不动。

**Tech Stack:** Vue 3.5、Vite 5、Element Plus 2、Pinia 3、Vue Router 4、Vitest 3 + @vue/test-utils + happy-dom、ESLint 9（flat config）+ eslint-plugin-vue + Prettier。

**Spec:** `docs/superpowers/specs/2026-12-29-frontend-ui-system-design.md`

## Global Constraints

- 不更换 UI 组件库、不引入 TypeScript、不改后端接口与权限模型。
- 页面和组件中禁止写死颜色、圆角、间距字面量，统一用 `--od-*` token 或 Element Plus 变量。
- 页面标题由 `PageContainer` 负责，`MainLayout` 顶栏不再重复显示页面标题。
- 查询区响应式栅格：宽屏 3 列、中屏 2 列、窄屏 1 列，字段标签宽 84px。
- `QueryTable` 的 `query` 不包含 `pageNum` / `pageSize`，分页由组件内部拥有；空字符串/null/undefined 查询参数不传给 `fetch`。
- 提交信息使用中文，结尾带 `Co-Authored-By: Claude Code <noreply@anthropic.com>`。
- 运行测试后必须结束自己启动的进程。

## Review Focus

- `QueryTable.fetch` 失败（网络/接口报错）后 `loading` 必须恢复为 false，不能卡住，且不产生未处理的 Promise 拒绝。
- 快速连续触发查询/切页/切 Tab 时，先发出的慢请求晚返回不能覆盖后发出的结果（请求序号守卫）。
- `FormDialog` 提交函数抛错时弹窗保持打开、`loading` 恢复；提交进行中连续点击「确定」只调用一次 `submit`。
- `QueryTable` 的 `embedded`（不渲染 `ContentCard`）与 `header` 插槽必须可用；`ServerListView` 切到制品库 Tab 时列与 `serverType=REPO` 参数同步变化。
- `QueryTable` 重置必须把 `query` 恢复为首次传入时的初值并回到第 1 页；切换每页条数也必须回到第 1 页。

---

### Task 1: 工具链与主题读取工具

**Files:**
- Modify: `opsdeck-ui/package.json`
- Create: `opsdeck-ui/vitest.config.js`
- Create: `opsdeck-ui/src/test/setup.js`
- Create: `opsdeck-ui/eslint.config.js`
- Create: `opsdeck-ui/.prettierrc.json`
- Create: `opsdeck-ui/src/utils/theme.js`
- Test: `opsdeck-ui/src/utils/theme.test.js`

**Interfaces:**
- Produces: `readToken(name: string, fallback?: string): string`（从 `src/utils/theme.js` 导出）
- Produces: `npm test`（vitest run）、`npm run lint`（eslint .）、`npm run format`（prettier）

- [ ] **Step 1: 安装 devDependencies 并加脚本**

Run:
```bash
cd opsdeck-ui
npm install -D vitest@^3.2.7 @vue/test-utils@^2.6.0 happy-dom@^21.0.4 \
  eslint@^9.39.0 @eslint/js@^9.39.0 eslint-plugin-vue@^10.14.0 prettier@^3.10.3 globals@^16.0.0
```
`package.json` scripts 增加 `"test": "vitest run"`、`"lint": "eslint ."`、`"format": "prettier --write \"src/**/*.{js,vue,css}\""`。

- [ ] **Step 2: 写失败测试 `src/utils/theme.test.js`**

```js
import { describe, it, expect } from 'vitest'
import { readToken } from './theme'

describe('readToken', () => {
  it('读取 documentElement 上的 CSS 变量', () => {
    document.documentElement.style.setProperty('--od-test-color', '#123456')
    expect(readToken('--od-test-color')).toBe('#123456')
  })
  it('变量不存在时返回 fallback', () => {
    expect(readToken('--od-missing', '#000000')).toBe('#000000')
  })
})
```

- [ ] **Step 3: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/utils/theme.test.js`
Expected: FAIL，提示找不到 `./theme`。

- [ ] **Step 4: 建 `vitest.config.js`、`src/test/setup.js`、ESLint/Prettier 配置并实现 `theme.js`**

`vitest.config.js`：使用 `defineConfig`（来自 `vitest/config`）+ `@vitejs/plugin-vue`，`test.environment = 'happy-dom'`，`test.setupFiles = ['./src/test/setup.js']`，`test.include = ['src/**/*.test.js']`。
`src/test/setup.js`：若 `globalThis.ResizeObserver` 不存在则提供最小实现（`observe/unobserve/disconnect` 空方法）。
`eslint.config.js`：flat config，忽略 `dist`、`node_modules`，启用 `@eslint/js` recommended 与 `eslint-plugin-vue` 的 `flat/recommended`；关闭纯风格类规则（`vue/max-attributes-per-line`、`vue/html-indent`、`vue/singleline-html-element-content-newline`、`vue/multiline-html-element-content-newline`、`vue/first-attribute-linebreak`、`vue/html-closing-bracket-newline`、`vue/html-self-closing`、`vue/attributes-order`、`vue/multi-word-component-names`），`no-unused-vars` 设为 warn（`argsIgnorePattern: '^_'`）；globals 含 browser + node。
`.prettierrc.json`：`{ "semi": false, "singleQuote": true, "printWidth": 120, "trailingComma": "none" }`。
`src/utils/theme.js`：

```js
/** 读取 CSS 设计 token（供 ECharts 等 JS 侧使用，CSS 仍是唯一颜色来源） */
export function readToken(name, fallback = '') {
  if (typeof window === 'undefined' || !document?.documentElement) return fallback
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}
```

- [ ] **Step 5: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/utils/theme.test.js`
Expected: 2 passed。

- [ ] **Step 6: Commit**

```bash
cd opsdeck-ui && git add package.json package-lock.json vitest.config.js src/test/setup.js eslint.config.js .prettierrc.json src/utils/theme.js src/utils/theme.test.js
git commit -m "chore: 搭建前端测试与代码检查工具链

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 2: 设计 token 与全局主题样式

**Files:**
- Create: `opsdeck-ui/src/styles/tokens.css`
- Create: `opsdeck-ui/src/styles/theme.css`
- Modify: `opsdeck-ui/src/styles/index.css`
- Modify: `opsdeck-ui/src/main.js`
- Test: `opsdeck-ui/src/styles/tokens.test.js`

**Interfaces:**
- Produces: CSS 变量 `--od-color-*`、`--od-bg-*`、`--od-border-color`、`--od-text-*`、`--od-sidebar-*`、`--od-radius-*`、`--od-shadow-*`、`--od-space-*`（取值见 spec §4.1）。

- [ ] **Step 1: 写失败测试 `src/styles/tokens.test.js`**

用 `node:fs` + `node:path` 读取 `tokens.css`、`index.css`、`theme.css`（`new URL('./tokens.css', import.meta.url)`）。断言：
```js
expect(tokens).toContain('--od-color-primary: #2563EB;')
expect(tokens).toContain('--od-bg-page: #F5F7FB;')
expect(tokens).toContain('--od-sidebar-bg: #0F172A;')
expect(tokens).toContain('--od-radius-lg: 14px;')
expect(theme).toContain('--el-color-primary: var(--od-color-primary);')
expect(theme).toContain('--el-border-radius-base: var(--od-radius-md);')
expect(index).not.toMatch(/\.page\s*\{[^}]*padding/)
```
- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/styles/tokens.test.js`
Expected: FAIL，文件不存在。

- [ ] **Step 3: 创建 `tokens.css` 与 `theme.css`，改 `index.css`、`main.js`**

`tokens.css`：`:root` 定义 spec §4.1 的全部颜色、圆角（`--od-radius-sm: 6px`、`md: 8px`、`lg: 14px`、`xl: 16px`）、阴影（`--od-shadow-card: 0 1px 2px rgba(15, 23, 42, 0.04)`、`--od-shadow-overlay: 0 12px 32px rgba(15, 23, 42, 0.12)`）、间距 `--od-space-1..6: 4/8/12/16/20/24/32px`。

`theme.css`：
- `:root` 覆盖 Element Plus：`--el-color-primary: var(--od-color-primary)` 及 `--el-color-primary-light-3/5/7/8/9`（主色与白色按 30/50/70/80/90% 混合）、`--el-color-primary-dark-2`（与黑色混 20%）；`success/warning/danger/info` 同样处理；
- `--el-text-color-primary/regular/secondary/placeholder`、`--el-border-color/-light/-lighter`、`--el-bg-color-page`、`--el-border-radius-base/small/round`、`--el-font-family` 映射到 `--od-*`；
- 基础组件扁平圆润：`.el-card` 圆角/边框/阴影、`.el-dialog` 圆角 `--od-radius-xl`、`.el-button` 圆角 8px 无渐变、`.el-tag` 圆角 6px 去边框、`.el-table` 变量覆盖（表头底 `--od-bg-subtle`、行 hover `--od-bg-subtle`、边框 `--od-border-color`）、输入类控件高度 32px 圆角 8px。
- 全局工具类 `.mono`、`.nowrap-col .cell` 保留在 `index.css`；删除 `.page { padding }` 规则；保留 `.toolbar` / `.pagination` 供未迁移页面过渡使用；`html/body/#app` 背景与文字改为 `var(--od-bg-page)` / `var(--od-text-primary)`。

`main.js` 引入顺序：`element-plus/dist/index.css` → `./styles/tokens.css` → `./styles/theme.css` → `./styles/index.css`。

- [ ] **Step 4: 运行测试与构建**

Run: `cd opsdeck-ui && npx vitest run src/styles/tokens.test.js && npm run build`
Expected: 测试通过，构建成功。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/styles src/main.js
git commit -m "feat: 增加前端设计 token 与 Element Plus 主题覆盖

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 3: 重做布局壳 MainLayout

**Files:**
- Modify: `opsdeck-ui/src/layouts/MainLayout.vue`

**Interfaces:**
- 依赖 Task 2 的 `--od-*` token。

- [ ] **Step 1: 重写 `MainLayout.vue` 样式与顶栏结构**

- 侧栏固定宽 224px，背景 `var(--od-sidebar-bg)`；品牌区高 56px，左侧圆角方块标识（`--od-color-primary` 底白字 `OD`）+ 白色文字 `OpsDeck`；
- 菜单颜色通过 `el-menu` CSS 变量设置为透明底、`var(--od-sidebar-text)` 文字、选中白字；菜单项高 40px、圆角 8px、左右外边距 10px；选中项背景 `var(--od-sidebar-active-bg)`；子菜单标题同样圆角 hover；
- 顶栏高 56px 白底、底部 `1px solid var(--od-border-color)`；移除左侧 `.title` 页面标题；右侧保留部门/环境 `el-select`（宽 220px）与用户下拉；
- 内容区 `el-main` 背景 `var(--od-bg-page)`，内边距 24px；
- 不写死颜色值，全部走 token。

- [ ] **Step 2: 构建验证**

Run: `cd opsdeck-ui && npm run build`
Expected: 构建成功。

- [ ] **Step 3: Commit**

```bash
cd opsdeck-ui && git add src/layouts/MainLayout.vue
git commit -m "feat: 重做前端布局壳为深色侧栏浅色内容区

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 4: PageContainer 与 ContentCard

**Files:**
- Create: `opsdeck-ui/src/components/PageContainer.vue`
- Create: `opsdeck-ui/src/components/ContentCard.vue`
- Test: `opsdeck-ui/src/components/__tests__/PageContainer.test.js`
- Test: `opsdeck-ui/src/components/__tests__/ContentCard.test.js`

**Interfaces:**
- `PageContainer` props `{ title?: string, description?: string }`；slots `extra`、默认；`title` 为空时取 `route.meta.title`。
- `ContentCard` props `{ title?: string, padding?: string }`（默认 `20px`）；slots `extra`、默认。

- [ ] **Step 1: 写失败测试**

`PageContainer.test.js`（用 `vi.mock('vue-router', () => ({ useRoute: () => ({ meta: { title: '服务器' } }) }))` 覆盖两种情况时改为 `vi.hoisted` 状态或两个测试文件；简单做法：mock 返回固定 `meta.title: '服务器'`，测默认标题 + 显式 `title="自定义"` + `description` + `extra` 插槽）：
```js
it('未传 title 时使用路由 meta.title', () => {
  const wrapper = mount(PageContainer)
  expect(wrapper.text()).toContain('服务器')
})
it('渲染显式标题、描述与 extra 插槽', () => {
  const wrapper = mount(PageContainer, {
    props: { title: '节点详情', description: '查看节点信息' },
    slots: { extra: '<button>刷新</button>', default: '<div>内容</div>' }
  })
  expect(wrapper.find('.page-title').text()).toBe('节点详情')
  expect(wrapper.text()).toContain('查看节点信息')
  expect(wrapper.text()).toContain('刷新')
  expect(wrapper.text()).toContain('内容')
})
```
`ContentCard.test.js`：断言 `title` 渲染、`extra` 与默认插槽渲染、`padding` 默认 `20px` 且可覆盖。

- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/PageContainer.test.js src/components/__tests__/ContentCard.test.js`
Expected: FAIL，组件不存在。

- [ ] **Step 3: 实现两个组件**

结构按 spec §4.3；样式只用 `--od-*` token：
- `PageContainer`：`.page-header` flex 两端对齐 + `margin-bottom: 16px`；`.page-title` 20px/600；`.page-desc` 13px `--od-text-secondary`。
- `ContentCard`：白底、`1px solid var(--od-border-color)`、`border-radius: var(--od-radius-lg)`、`box-shadow: var(--od-shadow-card)`；`.card-header` flex 两端对齐 `margin-bottom: 16px`；`.card-title` 15px/600。

- [ ] **Step 4: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/PageContainer.test.js src/components/__tests__/ContentCard.test.js`
Expected: 全部 passed。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/components/PageContainer.vue src/components/ContentCard.vue src/components/__tests__/PageContainer.test.js src/components/__tests__/ContentCard.test.js
git commit -m "feat: 增加页面骨架与内容卡片公共组件

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 5: 改造 StatusTag 与新增 StatCard

**Files:**
- Modify: `opsdeck-ui/src/components/StatusTag.vue`
- Create: `opsdeck-ui/src/components/StatCard.vue`
- Test: `opsdeck-ui/src/components/__tests__/StatusTag.test.js`
- Test: `opsdeck-ui/src/components/__tests__/StatCard.test.js`

**Interfaces:**
- `StatusTag` props 不变：`{ map: object, value: string|number }`。
- `StatCard` props `{ label: string, value?: string|number, unit?: string, tone?: 'primary'|'success'|'warning'|'danger'|'info' }`（tone 默认 `primary`）；slots `icon`、默认（补充说明）。

- [ ] **Step 1: 写失败测试**

`StatusTag.test.js`：挂载 Element Plus（`global: { plugins: [ElementPlus] }`），传入 `{ A: { label: '在线', tag: 'success' } }` 和 `'A'`，断言文本 `在线`、存在 `.status-tag`；传入未知值 `'X'` 断言显示 `X`。
`StatCard.test.js`：断言 label/value/unit 文本、tone class `tone-success`、默认插槽内容渲染。

- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/StatusTag.test.js src/components/__tests__/StatCard.test.js`
Expected: StatusTag 缺 `.status-tag` / StatCard 不存在而失败。

- [ ] **Step 3: 实现**

- `StatusTag`：`<el-tag :type="meta.tag" effect="light" disable-transitions class="status-tag">`，scoped 样式 `.status-tag { border: none; border-radius: 6px; font-weight: 500; }`。
- `StatCard`：白色圆角卡片（同 ContentCard 视觉），label 13px 次文字；value 24px/600；unit 13px 次文字；tone 只作用于图标容器（`icon` 插槽存在时显示，圆形/圆角软底色）。
- 组件内颜色只用 token。

- [ ] **Step 4: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/StatusTag.test.js src/components/__tests__/StatCard.test.js`
Expected: 全部 passed。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/components/StatusTag.vue src/components/StatCard.vue src/components/__tests__/StatusTag.test.js src/components/__tests__/StatCard.test.js
git commit -m "feat: 统一状态标签样式并增加指标卡组件

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 6: QueryTable 列表页组件

**Files:**
- Create: `opsdeck-ui/src/components/QueryTable.vue`
- Test: `opsdeck-ui/src/components/__tests__/QueryTable.test.js`

**Interfaces:**
- Consumes: `ContentCard`（Task 4）。
- Props：`columns: Array<{ prop: string, label: string, width?, minWidth?, align?, fixed?, formatter?: (value, row, index) => any, showOverflowTooltip?: boolean }>`、`fetch: (params) => Promise<{ list: any[], total: number }>`、`query: object`（默认 `{}`）、`rowKey`（默认 `'id'`）、`selectable`（默认 false）、`pageSizes`（默认 `[10, 20, 50, 100]`）、`defaultPageSize`（默认 20）、`embedded`（默认 false）。
- Slots：`header`；`search`（props `{ query, search, reset }`）；`toolbar`（props `{ query, search, reset, reload, selectedRows }`）；列插槽 `#[prop]`（props `{ row, index }`）；`empty`。
- Emits：`selection-change`（选中行数组）。
- Expose：`reload()`（保持当前页）、`search()`（回第 1 页重查）、`reset()`（恢复 query 初值 + 回第 1 页重查）。

- [ ] **Step 1: 写失败测试 `QueryTable.test.js`**

挂载辅助：
```js
const mountTable = (options = {}) =>
  mount(QueryTable, {
    props: {
      columns: [{ prop: 'name', label: '名称' }],
      fetch: vi.fn().mockResolvedValue({ list: [{ id: 1, name: '节点A' }], total: 1 }),
      query: reactive({ keyword: '', status: '' }),
      ...options.props
    },
    slots: options.slots,
    global: { plugins: [ElementPlus] }
  })
```
测试用例：
1. `首次加载把 query 查询及默认分页传给 fetch，空字符串参数被剔除`：`expect(fetch).toHaveBeenCalledWith({ pageNum: 1, pageSize: 20 })`，渲染 `节点A`。
2. `search 回到第 1 页、reload 保持当前页、reset 恢复 query 初值`：翻到第 2 页后 `search()` 传 `pageNum:1`；`reset()` 恢复 `keyword:''`；`reload()` 保持当前 `pageNum`。
3. `自定义列插槽与 formatter`：`slots: { name: '<template #name="{ row }"><b>{{ row.name }}</b></template>' }` 渲染 `<b>`；formatter 列返回计算值。
4. `工具栏插槽可拿到 selectedRows 与勾选事件`：`selectable: true`，调用组件内部 table 的 selection-change 或触发勾选（用 `wrapper.findComponent(ElTable).vm.$emit('selection-change', [{ id: 1 }])`），断言 emit `selection-change` 参数与 toolbar slot props `selectedRows.length === 1`。
5. `header 与 search 插槽渲染；embedded 时没有 ContentCard 外层`：断言 `.content-card` 不存在，`.qt-header` 存在；`search` 插槽渲染字段且自动出现「重置」「查询」按钮。
6. `fetch 失败时 loading 恢复且行清空、无未处理拒绝`：`fetch.mockRejectedValueOnce(new Error('boom'))`，等待后 `wrapper.vm` 无 `loading` 类且未抛出未处理拒绝（`await flushPromises()` 不 reject）。
7. `慢请求晚到不覆盖新结果`：`fetch` 第一次返回 deferred，第二次立即返回新行；调用 `search()` 两次，先 resolve 第一次再 resolve 第二次，最终渲染第二次结果（实现用递增 `requestSeq` 丢弃过期响应）。

- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/QueryTable.test.js`
Expected: FAIL，组件不存在。

- [ ] **Step 3: 实现 `QueryTable.vue`**

- 根组件用 `<component :is="embedded ? 'div' : ContentCard" class="query-table">` 包住全部内容，避免卡片套卡片时重复结构；
- 顶部顺序：`header` 插槽 → `search` 区域（`el-form :model="query" @submit.prevent="search"`，栅格 3/2/1 列，自带重置/查询按钮）→ 分割线 → `toolbar` 插槽（flex 行）→ `el-table`（`row-key`、`v-loading`、`selection-change`、`show-overflow-tooltip` 默认 true、空态插槽）→ 分页（`total > 0` 时显示）；
- 查询参数：`cleanQuery()` 过滤 `''`、`null`、`undefined`，保留 `0` 和 `false`；`fetch({ ...cleanQuery(), pageNum, pageSize })`；
- 数据加载加 `requestSeq` 守卫，过期响应直接丢弃；`try/catch/finally` 保证 loading 恢复，失败时 `rows = []`、`total = 0`；
- `reset()` 用 setup 时保存的 `initialQuery` 快照恢复 `props.query` 的每个键；`search()` 置 `pageNum = 1` 后加载；`reload()` 保持当前页；
- 分页 `size-change` 重置 `pageNum = 1`；
- 表格列遍历 `columns`：插槽优先 `#[col.prop]`（参数 `{ row, index }`），否则用 `col.formatter` 或 `row[col.prop] ?? '-'`；
- 选择列 `type="selection"` 在 `selectable` 时显示，`selection-change` 时更新 `selectedRows` 并 emit；
- `defineExpose({ reload, search, reset })`。

- [ ] **Step 4: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/QueryTable.test.js`
Expected: 全部 passed。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/components/QueryTable.vue src/components/__tests__/QueryTable.test.js
git commit -m "feat: 增加列表页查询表格公共组件

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 7: FormDialog 表单弹窗组件

**Files:**
- Create: `opsdeck-ui/src/components/FormDialog.vue`
- Test: `opsdeck-ui/src/components/__tests__/FormDialog.test.js`

**Interfaces:**
- Props：`modelValue: boolean`（必填）、`title?: string`、`width?: 'sm'|'md'|'lg'|number`（默认 `md`，对应 480/560/760px）、`submit: () => Promise<void>`（必填）、`formRef?: object`（可选，传入时提交前调用 `validate()`）。
- Slots：默认、`footer-extra`。
- Emits：`update:modelValue`、`submitted`。

- [ ] **Step 1: 写失败测试 `FormDialog.test.js`**

挂载时用 `global: { plugins: [ElementPlus], stubs: { teleport: true } }`，props `modelValue: true, title: '编辑', submit`。测试用例：
1. `渲染标题与默认插槽、底部有取消和确定按钮`。
2. `点击确定调用 submit，成功后关闭并派发 submitted`：`submit` resolve 后断言 `update:modelValue` 为 `false` 且 emit `submitted`。
3. `submit 抛错时保持打开、loading 恢复`：`submit` reject，断言没有 `update:modelValue false`，按钮 loading 结束。
4. `提交进行中连续点击确定只调用一次 submit`：deferred promise，点击两次，断言 `submit.mock.calls.length === 1`。
5. `传入 formRef 时校验失败不调用 submit`：`formRef = { validate: vi.fn().mockRejectedValue({ field: 'err' }) }`，点击确定后 `submit` 未被调用。
6. `footer-extra 插槽在底部渲染`。

- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/FormDialog.test.js`
Expected: FAIL，组件不存在。

- [ ] **Step 3: 实现 `FormDialog.vue`**

- `<el-dialog v-model="visible" :title="title" :width="dialogWidth" :close-on-click-modal="false" destroy-on-close>`；
- `width` 预设映射：`sm: '480px'`, `md: '560px'`, `lg: '760px'`，数字转 `${width}px`；
- footer：`<slot name="footer-extra" />` + 取消（`visible = false`）+ 确定（`:loading="loading"`，`@click="handleSubmit"`）；
- `handleSubmit`：`if (loading.value) return`；若 `props.formRef?.validate` 存在先 `await props.formRef.validate()`，失败（reject 或返回 false）直接 return；`loading = true`；`try { await props.submit(); visible.value = false; emit('submitted') } catch { /* 保持打开，错误提示由请求拦截器/校验负责 */ } finally { loading = false }`。

- [ ] **Step 4: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/components/__tests__/FormDialog.test.js`
Expected: 全部 passed。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/components/FormDialog.vue src/components/__tests__/FormDialog.test.js
git commit -m "feat: 增加表单弹窗公共组件

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 8: 迁移服务器列表为样板页

**Files:**
- Modify: `opsdeck-ui/src/views/server/ServerListView.vue`
- Test: `opsdeck-ui/src/views/server/ServerListView.test.js`

**Interfaces:**
- Consumes: `PageContainer`、`QueryTable`、`StatusTag`、`api/server.js` 的 `pageServers` / `removeServer`。

- [ ] **Step 1: 写失败测试 `ServerListView.test.js`**

`vi.mock('../../api/server', ...)` 提供 `pageServers`（按 `serverType` 返回 APP 一行、REPO 空列表）、`removeServer`；挂载时 `global: { plugins: [ElementPlus], stubs: { RouterLink: { template: '<a><slot /></a>' } } }`。断言：
```js
it('挂载后按 APP 类型加载服务器并展示列表行', async () => {
  const wrapper = mount(ServerListView, mountOptions)
  await flushPromises()
  expect(pageServers).toHaveBeenCalledWith(expect.objectContaining({ serverType: 'APP', pageNum: 1, pageSize: 20 }))
  expect(wrapper.text()).toContain('节点A')
})
it('切换到制品库 Tab 后按 REPO 类型重新查询并按新列配置渲染', async () => {
  // 设置 activeType 为 REPO 后调用 QueryTable 的 search（通过组件暴露或点击 el-tabs 触发）
  expect(pageServers).toHaveBeenCalledWith(expect.objectContaining({ serverType: 'REPO' }))
})
```
（实现时可用 `wrapper.findComponent(QueryTable).vm.search()` 触发或点击 tab；测试需覆盖 `serverType=REPO` 参数与列变化。）

- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/views/server/ServerListView.test.js`
Expected: FAIL（旧页面不满足新结构/参数）。

- [ ] **Step 3: 重写页面模板与脚本**

- 外层 `<PageContainer>`（标题自动取路由 meta「服务器」）；
- `<QueryTable ref="tableRef" :columns="columns" :fetch="fetchServers" :query="query" row-key="id">`；
- `query = reactive({ keyword: '', accessType: '', onlineStatus: '' })`（不含分页字段）；
- `columns` 用 `computed`：公共列（名称插槽 `#serverName` 用 `router-link`、类型、IP、接入方式、接入端口、状态、CPU、内存、磁盘）+ `activeType === 'APP'` 时追加默认 JDK/实例/实例安装目录/服务端口池，`REPO` 时追加存放根目录/磁盘剩余；
- `fetchServers = async ({ pageNum, pageSize, ...filters }) => { const data = await pageServers({ pageNum, pageSize, serverType: activeType.value, ...filters }); if (activeType.value === 'REPO') repoExists.value = Number(data.total || 0) > 0; return data }`；
- `#header` 放原有 `el-tabs`（运行节点 / 制品库），切换时 `tableRef.value?.search()`；
- `#search` 放关键词输入、接入方式 select、状态 select（`el-form-item` label + `v-model="query.xxx"`）；
- `#toolbar` 放原有新增服务器 / 新增 Agent / 新增制品库按钮逻辑；
- `onSaved`、删除成功后调用 `tableRef.value?.reload()` 并 `loadRepoExists()`；
- 删除 `.page`、`.toolbar`、`.pagination` 等重复样式，只保留 `.mono` 若需要（全局已有）；
- 保留原有业务逻辑（百分比、用量、磁盘剩余、删除确认文案、Agent 弹窗、表单弹窗 props/事件）。

- [ ] **Step 4: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/views/server/ServerListView.test.js`
Expected: 全部 passed。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/views/server/ServerListView.vue src/views/server/ServerListView.test.js
git commit -m "refactor: 服务器列表页迁移到统一页面骨架与查询表格

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 9: 迁移服务器表单弹窗为样板

**Files:**
- Modify: `opsdeck-ui/src/views/server/ServerFormDialog.vue`
- Test: `opsdeck-ui/src/views/server/ServerFormDialog.test.js`

**Interfaces:**
- Consumes: `FormDialog`；`api/server.js` 的 `createServer` / `updateServer` / `testConnection`；`utils/sm2.js` 的 `encryptSecret`。

- [ ] **Step 1: 写失败测试 `ServerFormDialog.test.js`**

`vi.mock('../../api/server')`、`vi.mock('../../utils/sm2', () => ({ encryptSecret: vi.fn(async (v) => `enc(${v})`) }))`。挂载 `ServerFormDialog`（`global: { plugins: [ElementPlus], stubs: { teleport: true } }`，props `modelValue: true, initialType: 'APP'`）。断言：
1. 打开后标题为「新增服务器」，底部有「测试连接」「取消」「确定」按钮；
2. 点击测试连接：填写 IP/用户名/密码后调用 `testConnection`（可简化为断言按钮存在与点击空表单提示，不强制完整流程；如实现成本高可只测渲染）；
3. `emits('saved')` 在直接调用提交成功后派发（通过填充必填字段并 stub `formRef.validate` 或点击确定 + mock createServer；若 Element Plus 表单校验在 happy-dom 下不可靠，则测试聚焦于弹窗结构与测试连接按钮，保存流程由手工验证）。

- [ ] **Step 2: 运行测试确认失败**

Run: `cd opsdeck-ui && npx vitest run src/views/server/ServerFormDialog.test.js`
Expected: FAIL（旧组件使用 el-dialog，不是 FormDialog）。

- [ ] **Step 3: 改造 `ServerFormDialog.vue`**

- 外层 `el-dialog` + 手写 footer 替换为 `<FormDialog v-model="visible" :title="dialogTitle" width="lg" :submit="save" :form-ref="formRef">`；
- `#footer-extra` 放「测试连接」按钮（`:loading="testing"`，`v-if="!isAgentServer"`）；
- 删除 `saving` ref 与 footer 的取消/保存按钮；`save()` 不再自己 `try/catch` 吞异常、不再自己设 `visible=false`，成功时保留 `ElMessage.success('已保存')` 并 `emit('saved')`，失败直接让异常抛给 `FormDialog`（保持打开）；
- 校验交给 `FormDialog` 传入的 `formRef`（`el-form` 的 ref 仍是 `formRef`）；
- 保留打开时 `watch(visible)` 重置表单逻辑与 `test()` 逻辑；
- 样式中的 `#909399` 等硬编码颜色改为 `var(--od-text-secondary)`。

- [ ] **Step 4: 运行测试确认通过**

Run: `cd opsdeck-ui && npx vitest run src/views/server/ServerFormDialog.test.js`
Expected: 全部 passed。

- [ ] **Step 5: Commit**

```bash
cd opsdeck-ui && git add src/views/server/ServerFormDialog.vue src/views/server/ServerFormDialog.test.js
git commit -m "refactor: 服务器表单弹窗迁移到统一表单弹窗组件

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```

---

### Task 10: 前端开发规范文档与全量验证

**Files:**
- Create: `docs/02-设计/前端开发规范.md`

- [ ] **Step 1: 编写规范文档**

按 spec §4.4 写：页面结构模板（列表页 / 表单弹窗 / 详情页 / 看板页，带最小代码骨架）、样式规则（只用 token、不写死颜色圆角间距、页面 scoped 只做布局）、状态常量与 `StatusTag`、路由/权限（`router/index.js` 注册 + `meta.title` + `meta.perm` + 后端权限码 + `v-perm`）、API 约定（按域 `api/*.js`、统一 `request`）、新增页面 checklist。

- [ ] **Step 2: 全量验证**

Run:
```bash
cd opsdeck-ui && npm run lint
cd opsdeck-ui && npm test
cd opsdeck-ui && npm run build
mvn -q -f opsdeck-backend/pom.xml clean test
```
Expected: lint 无 error（warning 可接受），前端测试全部 passed，构建成功，后端测试通过。

- [ ] **Step 3: 启动性验证**

Run: `cd opsdeck-ui && npm run dev -- --port 5174`（后台启动），`curl -fsS http://127.0.0.1:5174/ >/dev/null` 成功后再结束该进程。
Expected: HTTP 200 后进程已结束。

- [ ] **Step 4: Commit**

```bash
cd /Users/txran/Documents/LearningSpace/opsdeck && git add docs/02-设计/前端开发规范.md
git commit -m "docs: 增加前端开发规范与页面模板

Co-Authored-By: Claude Code <noreply@anthropic.com>"
```
