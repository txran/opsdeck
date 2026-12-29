import { describe, it, expect } from 'vitest'
import { readFileSync, readdirSync } from 'node:fs'
import path from 'node:path'

const read = (name) => readFileSync(new URL(`./${name}`, import.meta.url), 'utf8')

describe('设计 token 与全局主题', () => {
  it('tokens.css 定义核心视觉变量', () => {
    const tokens = read('tokens.css')
    expect(tokens).toContain('--od-color-primary: #2563EB;')
    expect(tokens).toContain('--od-bg-page: #F2F5FA;')
    expect(tokens).toContain('--od-border-color: #DCE3EE;')
    expect(tokens).toContain('--od-font-mono:')
    expect(tokens).toContain('--od-sidebar-bg: #0F172A;')
    expect(tokens).toContain('--od-radius-lg: 14px;')
  })

  it('theme.css 把 Element Plus 变量映射到设计 token', () => {
    const theme = read('theme.css')
    expect(theme).toContain('--el-color-primary: var(--od-color-primary);')
    expect(theme).toContain('--el-border-radius-base: var(--od-radius-md);')
  })

  it('index.css 与各页面都不再给 .page 设置内边距，避免与布局壳双层留白', () => {
    const index = read('index.css')
    expect(index).not.toMatch(/\.page\s*\{[^}]*padding/)

    const viewsDir = path.resolve(process.cwd(), 'src/views')
    const offenders = readdirSync(viewsDir, { recursive: true })
      .map((file) => String(file))
      .filter((file) => file.endsWith('.vue'))
      .filter((file) => /\.page\s*\{[^}]*padding/.test(readFileSync(path.join(viewsDir, file), 'utf8')))
    expect(offenders).toEqual([])
  })

  it('公共组件与布局壳的间距使用设计 token', () => {
    const files = [
      '../components/PageContainer.vue',
      '../components/ContentCard.vue',
      '../components/QueryTable.vue',
      '../components/FormDialog.vue',
      '../components/StatCard.vue',
      '../layouts/MainLayout.vue'
    ]
    const spacingRe = /(?:^|[;{\s])(padding|margin|gap|row-gap|column-gap)(?:-[a-z]+)?\s*:\s*[^;{}]*\b\d+px/m
    const offenders = files.filter((file) => {
      const src = readFileSync(path.resolve(process.cwd(), 'src', file.replace(/^\.\.\//, '')), 'utf8')
      const style = src.match(/<style[^>]*>([\s\S]*?)<\/style>/)
      return style && spacingRe.test(style[1])
    })
    expect(offenders).toEqual([])
  })
})
