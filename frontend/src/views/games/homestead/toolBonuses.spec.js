import { describe, expect, it } from 'vitest'
import { BONUS_META, offhandBonusRows, toolBonusRows } from './toolBonuses'

describe('工具详情加成', () => {
  const effects = [
    { kind: 'SPEED', bp: 400, minTier: 1 },
    { kind: 'XP', bp: 150, minTier: 1 },
    { kind: 'YIELD', bp: 50, minTier: 5 },
  ]

  it('按阶线性叠加到起始阶，未解锁的效果不出现', () => {
    expect(toolBonusRows(effects, 4, 10000)).toEqual([
      { code: 'speedBp', bp: 1600 },
      { code: 'xpBp', bp: 600 },
    ])
  })

  it('强化倍率向下取整，辅材效果并入同一项加成', () => {
    const spec = { effects: [{ kind: 'SPEED', bp: 110, target: 'WOOD' }] }
    expect(toolBonusRows(effects, 5, 11250, spec)).toEqual([
      { code: 'speedBp', bp: 2360 },
      { code: 'xpBp', bp: 843 },
      { code: 'yieldBp', bp: 56 },
    ])
  })

  it('副手工具按阶位换成对应工作加成，未知编码不显示', () => {
    expect(offhandBonusRows('OFF_GATHER', 600)).toEqual([{ code: 'yieldBp', bp: 600 }])
    expect(offhandBonusRows('OFF_PROCESS', 0)).toEqual([])
    expect(offhandBonusRows('UNKNOWN', 300)).toEqual([])
    expect(Object.keys(BONUS_META)).toEqual(expect.arrayContaining(['speedBp', 'yieldBp', 'saveBp', 'efficiencyBp']))
  })
})
