import { describe, expect, it } from 'vitest'
import { encounterDrops, wildDrops } from './monsterDrops'

const grade = { code: 'HARD', loot_bp: 14000, rare_bp: 14000 }
const rates = { battle: { HARD: { normal: 7000, boss: 28000, deepBoss: 40000 } }, special: 30000 }
const base = {
  code: 'BIRD',
  map: { code: 'HUNT_1', boss: 'BOAR', shard: 'SHARD' },
  grade,
  rates,
  rareBp: 465,
  action: {
    battle: { books: ['BOOK_A', 'BOOK_B'], minLoot: 1, maxLoot: 2 },
    yields: [{ item: 'FEATHER', qty: 1 }],
    rares: [{ item: 'SHARD', qty: 1, chancePpm: 2500, pity: 1 }],
  },
}
describe('固定怪物掉落', () => {
  it('按站位区分领阵和随从，装备只加稀有材料概率', () => {
    const books = [
      { item: 'BOOK_A', qty: 1, ppm: 3500 },
      { item: 'BOOK_B', qty: 1, ppm: 3500 },
    ]
    expect(encounterDrops(base)).toEqual([{ item: 'FEATHER', qty: '1–3', ppm: 1000000 }, { item: 'SHARD', qty: 1, ppm: 3662 }, ...books])
    expect(encounterDrops({ ...base, companion: true })).toEqual([{ item: 'FEATHER', qty: '1–2', ppm: 550000 }, ...books])
  })
  it('首领碎片与额外掉落分列，显示当前已解锁的手札图样', () => {
    const rows = encounterDrops({
      ...base,
      code: 'BOAR',
      map: { ...base.map, deep: true },
      campaign: { trailPatterns: { BOAR: ['BP_TRAIL_WOOD_A'] } },
    })
    expect(rows.filter((row) => row.item === 'SHARD')).toEqual([
      { item: 'SHARD', qty: '2–3', ppm: 1000000 },
      { item: 'SHARD', qty: 1, ppm: 3662, extra: true },
    ])
    expect(rows.find((row) => row.item === 'BOOK_A').ppm).toBe(20000)
    expect(rows.at(-1)).toMatchObject({ patterns: ['BP_TRAIL_WOOD_A'], ppm: 30000 })
  })
  it('奇境按支路取数量，技能书归属不变', () => {
    const index = [{ foes: [{ id: 3, drop: 'LEAF', books: ['BOOK_A'], bookPpm: 20000 }] }]
    expect(wildDrops(index, 'WILD_3', 'WILD_0_A')[0].qty).toBe(1)
    expect(wildDrops(index, 'WILD_3', 'WILD_0_B')).toEqual([
      { item: 'LEAF', qty: 2, ppm: 1000000 },
      { item: 'BOOK_A', qty: 1, ppm: 20000 },
    ])
  })
})
