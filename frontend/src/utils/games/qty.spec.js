import { describe, expect, it } from 'vitest'
import { affordableQty, clampQty, qtyPresets, qtyTotal } from './qty'

describe('qty helpers', () => {
  it('clamps into [1, max] and falls back to 1', () => {
    expect(clampQty(0, { max: 128 })).toBe(1)
    expect(clampQty(-5, { max: 128 })).toBe(1)
    expect(clampQty(999, { max: 128 })).toBe(128)
    expect(clampQty('42', { max: 128 })).toBe(42)
    expect(clampQty('abc', { max: 128 })).toBe(1)
    expect(clampQty(undefined, { max: 128 })).toBe(1)
    // 上限缺省时按 9999 夹取;max 小于 min 时以 min 为准
    expect(clampQty(20000)).toBe(9999)
    expect(clampQty(3, { min: 5, max: 2 })).toBe(5)
  })

  it('keeps preset chips inside the cap and always ends with 全部', () => {
    expect(qtyPresets(1284)).toEqual([1, 10, 100, 1284])
    expect(qtyPresets(30)).toEqual([1, 10, 30])
    expect(qtyPresets(3)).toEqual([1, 3])
    expect(qtyPresets(1)).toEqual([1])
    // 99 上限(使用)时 10 与 全部 都在,100 不出现
    expect(qtyPresets(99)).toEqual([1, 10, 99])
  })

  it('rounds total once on the sum, matching the server', () => {
    expect(qtyTotal(2, 200)).toBe(400)
    expect(qtyTotal(2, 200, 500)).toBe(420)
    // 单价 1.5 不整:合计按总和取整,而不是逐件取整后相加
    expect(qtyTotal(3, 3)).toBe(9)
    expect(qtyTotal(0, 50)).toBe(0)
    expect(qtyTotal(2, 0)).toBe(0)
  })

  it('caps purchases by budget', () => {
    expect(affordableQty(100, 10)).toBe(10)
    expect(affordableQty(95, 10)).toBe(9)
    expect(affordableQty(0, 10)).toBe(1)
    expect(affordableQty(1000, 0)).toBe(9999)
    expect(affordableQty(1000, 10, { max: 30 })).toBe(30)
  })
})
