import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'

const read = (name) => readFileSync(new URL(`./${name}`, import.meta.url), 'utf8')

describe('设计 token 与全局主题', () => {
  it('tokens.css 定义核心视觉变量', () => {
    const tokens = read('tokens.css')
    expect(tokens).toContain('--od-color-primary: #2563EB;')
    expect(tokens).toContain('--od-bg-page: #F5F7FB;')
    expect(tokens).toContain('--od-sidebar-bg: #0F172A;')
    expect(tokens).toContain('--od-radius-lg: 14px;')
  })

  it('theme.css 把 Element Plus 变量映射到设计 token', () => {
    const theme = read('theme.css')
    expect(theme).toContain('--el-color-primary: var(--od-color-primary);')
    expect(theme).toContain('--el-border-radius-base: var(--od-radius-md);')
  })

  it('index.css 不再给 .page 设置内边距，避免与布局壳双层留白', () => {
    const index = read('index.css')
    expect(index).not.toMatch(/\.page\s*\{[^}]*padding/)
  })
})
