import { describe, expect, it } from 'vitest'
import { HOVER_STAT_LIMIT, hoverCardPlacement, hoverStatsOf, normalizeItemCode, statLineText } from './itemHover'

describe('itemHover', () => {
  it('normalizeItemCode strips known prefixes and trims', () => {
    expect(normalizeItemCode('ITEM:WOOD')).toBe('WOOD')
    expect(normalizeItemCode('GEAR:IRON_SWORD')).toBe('IRON_SWORD')
    expect(normalizeItemCode(' TOOL:AXE ')).toBe('AXE')
    expect(normalizeItemCode('PROF:FARM')).toBe('FARM')
    expect(normalizeItemCode('')).toBe('')
    expect(normalizeItemCode(null)).toBe('')
  })

  it('hoverCardPlacement prefers right side and flips left near the viewport edge', () => {
    const anchor = { left: 100, top: 80, right: 140, bottom: 120, width: 40, height: 40 }
    expect(hoverCardPlacement(anchor, { width: 200, height: 120 }, { width: 800, height: 600 })).toEqual({
      left: 150,
      top: 80,
    })
    const nearRight = { left: 650, top: 80, right: 690, bottom: 120, width: 40, height: 40 }
    expect(hoverCardPlacement(nearRight, { width: 200, height: 120 }, { width: 800, height: 600 }).left).toBe(440)
  })

  it('hoverCardPlacement clamps vertically inside the viewport', () => {
    const low = { left: 100, top: 540, right: 140, bottom: 580, width: 40, height: 40 }
    const place = hoverCardPlacement(low, { width: 200, height: 160 }, { width: 800, height: 600 })
    expect(place.top).toBe(430)
    const tiny = hoverCardPlacement(low, { width: 200, height: 900 }, { width: 800, height: 600 })
    expect(tiny.top).toBeGreaterThanOrEqual(0)
  })

  it('hoverStatsOf prefers hoverStats, falls back to stats, limits rows and normalizes text', () => {
    const guide = {
      hoverStats: ['第一行', { code: 'powerBp', text: '战力 +10' }, '第三行', '第四行', '第五行', '第六行'],
      stats: ['完整一行'],
    }
    const rows = hoverStatsOf(guide)
    expect(rows).toHaveLength(HOVER_STAT_LIMIT)
    expect(rows[1]).toEqual({ code: 'powerBp', text: '战力 +10' })
    expect(hoverStatsOf({ stats: ['只剩完整行'] })).toEqual([{ text: '只剩完整行' }])
    expect(hoverStatsOf(null)).toEqual([])
  })

  it('statLineText handles strings and objects', () => {
    expect(statLineText('文本')).toBe('文本')
    expect(statLineText({ code: 'x', text: '属性' })).toBe('属性')
    expect(statLineText(null)).toBe('')
  })
})
