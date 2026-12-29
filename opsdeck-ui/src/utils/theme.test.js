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
