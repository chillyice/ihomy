import { expect, it } from 'vitest'
import { COMBAT_STATS } from '@/utils/games/homesteadStats'
import { compareGear } from '@/utils/games/homesteadComparison'
import { statArt } from './statArt'

const work = [
  'speedBp',
  'xpBp',
  'yieldBp',
  'rareBp',
  'essenceBp',
  'efficiencyBp',
  'saveBp',
  'sellBonusBp',
  'powerBp',
  'capHours',
  'taskWorkSpeedBp',
  'taskDamageBp',
]
const workAliases = ['taskWorkXpBp']
const derived = ['evadeBp', 'physicalResistBp', 'magicResistBp', 'armor', 'elementResist', 'intervalMs', 'hasteBp', 'controlResistBp']

it('战斗目录、工作加成与派生属性各有独立的图集位置', () => {
  const codes = [...COMBAT_STATS.map(({ id }) => id), ...work, ...derived]
  const cells = new Set()
  for (const code of codes) {
    const art = statArt[code]
    expect(art?.backgroundImage, code).toBeTruthy()
    expect(art.backgroundPosition, code).toBeTruthy()
    cells.add(art.backgroundImage + art.backgroundPosition)
  }
  expect(cells.size).toBe(codes.length)
  expect(statArt.gatherProcessBp.backgroundImage).toBeTruthy()
  expect(statArt.taskWorkXpBp).toEqual(statArt.xpBp)
  expect(statArt.UNKNOWN).toBeUndefined()
})

it('试穿对比沿用原属性图标，工作加成分组和气血上限变化不影响匹配', () => {
  const allWork = [...work, ...workAliases]
  const snapshot = {
    before: { power: 12, maxHp: 120, stats: { ATK_WOOD: 5 } },
    after: { power: 14, maxHp: 135, stats: { ATK_WOOD: 6 } },
    work: allWork.map((key) => ({ skill: 'WOOD', key, before: 0, after: 12 })),
  }
  const changes = compareGear(snapshot, [{ code: 'WOOD', name: 'WOOD' }], [], (key) => key)
  expect(changes.work.map((row) => row.statCode)).toEqual(allWork)
  expect(changes.combat.map((row) => row.statCode)).toEqual(['powerBp', 'HP', 'ATK_WOOD'])
})
