import { describe, expect, it } from 'vitest'
import { directSale } from './directSale'

describe('直售报价', () => {
  const twig = { code: 'MULBERRY_BRANCH', qty: 27, price: 3, basePrice: 3, sellBonusBp: 0 }
  it('直售 20 根桑枝刚好换够首把斧的铜板，不动松枝和原木', () => {
    expect(directSale(twig, [], 20)).toEqual({ count: 20, left: 7, coins: 60 })
    expect(directSale(twig, [], 100)).toEqual({ count: 27, left: 0, coins: 81 })
    expect(directSale(twig, [], 2.9)).toEqual({ count: 2, left: 25, coins: 6 })
  })
  it('赶集溢价只算额度内的件数，加成按整单向下取整', () => {
    const market = [
      { code: 'PINE_TWIG', price: 9, remaining: 100 },
      { code: 'MULBERRY_BRANCH', price: 5, remaining: 2 },
    ]
    expect(directSale({ ...twig, price: 5, sellBonusBp: 1000 }, market, 9)).toEqual({ count: 9, left: 18, coins: 34 })
  })
  it('新手推荐不会卖出空背包、无法出售的物品或超过每笔上限', () => {
    expect(directSale(undefined, [], 5)).toBeNull()
    expect(directSale({ ...twig, price: 0 }, [], 5)).toBeNull()
    expect(directSale({ ...twig, qty: 0 }, [], 5)).toBeNull()
    expect(directSale({ ...twig, qty: 50000 }, [], 20000).count).toBe(9999)
  })
})
