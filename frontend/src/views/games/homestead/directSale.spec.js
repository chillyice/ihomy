import { describe, expect, it } from 'vitest'
import { harvestExample } from '@/utils/games/homestead'
import { directSale, kitchenLimit, kitchenSale } from './directSale'

describe('直售报价', () => {
  const twig = { code: 'MULBERRY_BRANCH', qty: 27, price: 3, basePrice: 3, sellBonusBp: 0 }
  it('直售 20 根桑枝刚好换够首把斧的铜板，不动松枝和原木', () => {
    expect(directSale(twig, [], 20)).toEqual({ count: 20, left: 7, coins: 60, extra: 0, carryBp: 0 })
    expect(directSale(twig, [], 100)).toEqual({ count: 27, left: 0, coins: 81, extra: 0, carryBp: 0 })
    expect(directSale(twig, [], 2.9)).toEqual({ count: 2, left: 25, coins: 6, extra: 0, carryBp: 0 })
  })
  it('赶集溢价只算额度内的件数，加成按整单计算并保留零钱', () => {
    const market = [
      { code: 'PINE_TWIG', price: 9, remaining: 100 },
      { code: 'MULBERRY_BRANCH', price: 5, remaining: 2 },
    ]
    expect(directSale({ ...twig, price: 5, sellBonusBp: 1000 }, market, 9)).toEqual({
      count: 9,
      left: 18,
      coins: 34,
      extra: 3,
      carryBp: 1000,
    })
  })
  it('按整笔报价叠加上次余数，小额连卖不会逐件丢失加成', () => {
    const row = { ...twig, basePrice: 1, price: 1, sellBonusBp: 100, sellCarryBp: 9200 }
    expect(directSale(row, [], 7)).toEqual({ count: 7, left: 20, coins: 7, extra: 0, carryBp: 9900 })
    expect(directSale(row, [], 8)).toEqual({ count: 8, left: 19, coins: 9, extra: 1, carryBp: 0 })
    expect(row.sellCarryBp).toBe(9200)
  })
  it('采集多收显示实际产出区间内的示例，能区分整份和余数', () => {
    expect(harvestExample({ qty: 4, qtyMax: 8 }, 100)).toEqual({ qty: 8, percent: 1, guaranteed: 0, chance: 8 })
    expect(harvestExample({ qty: 8, qtyMax: 16 }, 2000)).toEqual({ qty: 8, percent: 20, guaranteed: 1, chance: 60 })
    expect(harvestExample({ qty: 4 }, 2500)).toEqual({ qty: 4, percent: 25, guaranteed: 1, chance: 0 })
    expect(harvestExample({ qty: 4 }, 0)).toBeNull()
  })
  it('新手推荐不会卖出空背包、无法出售的物品或超过每笔上限', () => {
    expect(directSale(undefined, [], 5)).toBeNull()
    expect(directSale({ ...twig, price: 0 }, [], 5)).toBeNull()
    expect(directSale({ ...twig, qty: 0 }, [], 5)).toBeNull()
    expect(directSale({ ...twig, qty: 50000 }, [], 20000).count).toBe(9999)
  })
})

describe('客栈供货', () => {
  const food = { qty: 6, kitchenPrice: 105, sellBonusBp: 500, price: 0 }
  it('按赶集余量整单报价，未收的仍在背包', () => {
    expect(kitchenSale(food, { quota: 60, used: 57 }, 6)).toMatchObject({ count: 3, coins: 330, left: 3, carryBp: 7500 })
    expect(kitchenSale(food, { quota: 60, used: 0 }, 120)).toMatchObject({ count: 6, coins: 661, left: 0 })
    expect(directSale(food, [], 2)).toBeNull()
  })
  it('没有报价或当日无余量时不可供货', () => {
    expect(kitchenSale({ qty: 3 }, { quota: 60, used: 0 }, 3)).toBeNull()
    expect(kitchenSale(food, { quota: 60, used: 60 }, 2)).toBeNull()
    expect(kitchenLimit(null)).toBe(0)
    expect(kitchenLimit({ quota: 60, used: 63 })).toBe(0)
  })
})
