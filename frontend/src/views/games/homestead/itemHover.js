/** 悬停浮卡最多展示几条效果/属性,完整明细留给点击详情 */
export const HOVER_STAT_LIMIT = 5

/** 去掉选择器/图块可能带上的前缀,还原成内容表里的物品码 */
export function normalizeItemCode(raw) {
  if (typeof raw !== 'string') return ''
  return raw.trim().replace(/^(?:ITEM|GEAR|TOOL|PROF):/, '')
}

/**
 * 悬停浮卡相对锚点的位置:优先贴右侧,右边放不下翻到左侧,再夹在视口内。
 * rect/size/viewport 均只需要 { left, top, right, width, height } 这几个字段。
 */
export function hoverCardPlacement(rect, size, viewport, gap = 10) {
  if (!rect || !size || !viewport) return { left: 0, top: 0 }
  const vw = viewport.width
  const vh = viewport.height
  const margin = Math.min(gap, Math.max(4, Math.min(vw, vh) / 8))
  let left = rect.right + gap
  if (left + size.width > vw - margin) {
    const flipped = rect.left - gap - size.width
    left = flipped >= margin ? flipped : vw - margin - size.width
  }
  left = Math.max(margin, Math.min(left, vw - margin - size.width))
  let top = rect.top
  if (top + size.height > vh - margin) top = vh - margin - size.height
  top = Math.max(margin, Math.min(top, vh - margin - size.height))
  return { left: Math.round(left), top: Math.round(top) }
}

/** 取悬停浮卡要展示的主要效果/属性行,统一成 { code?, text } */
export function hoverStatsOf(guide, limit = HOVER_STAT_LIMIT) {
  const rows = guide?.hoverStats || guide?.stats || []
  return rows
    .slice(0, limit)
    .map((line) => (typeof line === 'string' ? { text: line } : line))
    .filter((line) => line && line.text)
}

export function statLineText(line) {
  if (typeof line === 'string') return line
  return line?.text || ''
}
