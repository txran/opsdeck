/** 读取 CSS 设计 token（供 ECharts 等 JS 侧使用，CSS 仍是唯一颜色来源） */
export function readToken(name, fallback = '') {
  if (typeof window === 'undefined' || !document?.documentElement) return fallback
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}
