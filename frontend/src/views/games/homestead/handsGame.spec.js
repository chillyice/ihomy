import { describe, it, expect } from 'vitest'
import { playableSite } from './sceneWork'
import { trades, regions, points } from './sceneAtlas'
import { gameTier, practiceReason } from './handsGame'
describe('场内开局', () => {
  it('九个地区的每个采集点都带上技能与地阶，包括首阶别名', () => {
    regions.forEach((id, index) => {
      const games = points(id)
        .map(([, , key, to]) => playableSite(to || key))
        .filter(Boolean)
      expect(games.map((s) => s.skill)).toEqual(trades)
      expect(games.every((s) => s.tier === index + 1)).toBe(true)
    })
  })
  it('作坊与备料台同场开局，服务设施保留原入口', () => {
    for (const skill of ['COOKING', 'BREWING', 'CRAFT', 'SEWING', 'SMITH', 'ALCHEMY']) {
      const site = playableSite(skill)
      expect(site.skill).toBe(skill)
      expect(playableSite('recipe:' + skill + ':DISH')).toEqual({ ...site, recipe: 'DISH' })
      expect(playableSite(site.id)).toEqual(site)
    }
    for (const code of ['TRADE', 'ENHANCE', 'SALVAGE', 'z:WOOD:10', 'site:WORKSHOP', 'BAG', 'chamber'])
      expect(playableSite(code)).toBeNull()
    expect(gameTier({ code: 'P2_FOOD_T7_FINISH_1' }, 0)).toBe(7)
    expect(gameTier({ code: 'X' }, 8)).toBe(8)
  })
  it('不覆盖旧队列，不为无料、未解锁或队尾存量未知的项目开工', () => {
    const ok = { state: 'READY', inputs: [{}] },
      queue = [{ times: 2 }]
    expect(practiceReason(ok, false, [])).toBe('')
    expect(practiceReason(ok, true, queue, 2)).toBe('full')
    expect(practiceReason(ok, false, [{ times: 0 }], 2)).toBe('endless')
    expect(practiceReason(ok, false, queue, null)).toBe('reserved')
    expect(practiceReason(ok, false, queue, 0)).toBe('reserved')
    expect(practiceReason(ok, false, queue, 1)).toBe('')
    expect(practiceReason({ ...ok, inputs: [] }, false, queue, null)).toBe('')
    for (const state of ['MATERIALS', 'LOCKED', 'BUILDING']) expect(practiceReason({ ...ok, state }, false, [])).toBeTruthy()
  })
})
