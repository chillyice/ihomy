import { describe, expect, it } from 'vitest'
import { homesteadBadges } from './homesteadBadges'

describe('小院导航红点', () => {
  const job = { code: 'G2_WOOD_T7_MAIN', seconds: 24, yields: [{ item: 'WOOD', qty: 4, qtyMax: 8 }] }
  const hired = { skill: 'WOOD', hired: true, action: job.code, perMs: 24000, lastSettleAt: 10000, pendingCapMs: 43200000 }
  const base = {
    questInfo: { points: 0, visitor: { claimed: true } },
    questSlots: [],
    apprentice: { keepBp: 4000, rows: [] },
    actions: { [job.code]: job },
    nowMs: 69999,
    weekly: { rows: [] },
    discoveries: [],
    contentActions: [],
  }

  it('汇总任务、周常、学徒、访客与采集发现的可领取数量', () => {
    const badges = homesteadBadges({
      ...base,
      questInfo: { points: 50, visitor: { claimed: false } },
      questSlots: [{ claimable: true }, { claimable: false }, { claimable: true }],
      weekly: {
        rows: [
          { claimed: false, progress: 3, target: 3 },
          { claimed: true, progress: 3, target: 3 },
          { claimed: false, progress: 2, target: 3 },
        ],
      },
      apprentice: { keepBp: 4000, rows: [hired, { ...hired, skill: 'STONE', hired: false }] },
      discoveries: [
        { key: 'D2_WOOD_2_abc', available: 2 },
        { key: 'D2_WOOD_2_def', available: 0 },
        { key: 'D2_STONE_2_ghi', available: 1 },
      ],
      contentActions: [
        { skill: 'WOOD', discoveries: [{ key: 'D2_WOOD_2_abc' }, { key: 'D2_WOOD_2_def' }] },
        { skill: 'STONE', discoveries: [{ key: 'D2_STONE_2_ghi' }] },
      ],
    })
    expect(badges).toEqual({ QUEST: 3, YARD: 1, WEEKLY: 1, WOOD: 2, STONE: 1 })
  })

  it('未达成或已领取时不点亮,学徒够一整批才提醒', () => {
    expect(homesteadBadges(base)).toEqual({})
    expect(homesteadBadges({ ...base, questInfo: { points: 49, visitor: { claimed: true } } })).toEqual({})
    expect(
      homesteadBadges({
        ...base,
        apprentice: { keepBp: 4000, rows: [hired] },
        nowMs: 69999,
      }),
    ).toEqual({})
    expect(
      homesteadBadges({
        ...base,
        apprentice: { keepBp: 4000, rows: [hired] },
        nowMs: 70000,
      }),
    ).toEqual({ APPRENTICE: 1 })
  })
})
