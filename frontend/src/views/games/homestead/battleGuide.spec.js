import { expect, it } from 'vitest'
import { battleOpponents, battleSupplies } from './battleGuide'

it('战前只计食盒和水囊中的即时补给，持续回复和普通饮品不计', () => {
  const result = battleSupplies([
    {
      bag: 'FOOD',
      cap: 2,
      slots: [
        { kind: 'HEAL', qty: 3 },
        { kind: 'REGEN_HP', qty: 9 },
      ],
    },
    {
      bag: 'DRINK',
      cap: 3,
      slots: [
        { kind: 'HEAL', qty: 2 },
        { kind: 'RESTORE_MP', qty: 4 },
        { kind: 'SPEED', qty: 5 },
      ],
    },
    { bag: 'DRINK', cap: 0, slots: [{ kind: 'RESTORE_MP', qty: 10 }] },
  ])
  expect(result).toEqual({ HEAL: 5, RESTORE_MP: 4 })
  expect(battleSupplies()).toEqual({ HEAL: 0, RESTORE_MP: 0 })
})

it('单挑仅看当前对手，整轮和深处按地图标出首领', () => {
  const map = { monsters: ['A', 'B', 'A'], boss: 'C' }
  expect(battleOpponents('ONE', 'B', map)).toEqual([{ code: 'B', boss: false }])
  for (const mode of ['REGION', 'DEEP']) {
    expect(battleOpponents(mode, 'REGION', map)).toEqual([
      { code: 'A', boss: false },
      { code: 'B', boss: false },
      { code: 'C', boss: true },
    ])
  }
  expect(battleOpponents('DEEP', '', null)).toEqual([])
})
