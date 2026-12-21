import { describe, it, expect } from 'vitest'
import { armament } from './weaponRoutes'
import { artMessages, isRoute, stages, workArt } from './artMessages'
describe('武库成长与铭纹', () => {
  it('十五条路线都有四档并与武器等级对应', () => {
    const routes = Object.keys(artMessages.en).filter(isRoute)
    expect(routes).toHaveLength(15)
    for (const key of routes) {
      for (const locale of ['zh-CN', 'en']) {
        const row = armament({ branch: key, requireLevel: 50 })
        expect(artMessages[locale][key].s).toHaveLength(4)
        expect(stages.filter((n) => row.artLevel >= n)).toEqual([25, 50])
      }
    }
  })
  it('同工作线区分打造和掉落，中英内容对齐', () => {
    expect(Object.keys(artMessages.en).sort()).toEqual(Object.keys(artMessages.zh).sort())
    expect(workArt({ workLine: 'WOOD', code: 'SPIRIT_BELL' })).toEqual({ key: 'SPIRIT_BELL', kind: 'drop' })
    expect(workArt({ workLine: 'COOKING', code: 'CLOTH_APRON' }).kind).toBe('craft')
    expect(workArt({ workLine: 'TRADE', code: 'MIDAS_RING' }).kind).toBe('service')
    expect(workArt({ code: 'STAR_SABRE' })).toBeNull()
    expect(armament({ slot: 'NECK' }).imprintSlot).toBe(true)
  })
})
