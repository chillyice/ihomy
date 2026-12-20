import { describe, expect, it } from 'vitest'
import { bagAvailability, consumeLimits, mealPlan, bargainRange, bargainUnit, swapTotals } from './homesteadBag'

const minute = 60000
const pie = { code: 'PIE', qty: 100, buff: { minutes: 18, bp: 325 } }
const limits = consumeLimits()
const active = (item, minutes) => ({ item, kind: 'YIELD', bp: 400, remainingMs: minutes * minute })
describe('背包整单预览', () => {
  it('满三种增益仍能用一份急救，急饮只可放水囊，持续恢复仍按份续时', () => {
    const meal = (kind) => ({ ...pie, buff: { ...pie.buff, kind } })
    const activeMeals = [active('A', 1), active('B', 2), active('C', 9)]
    expect(mealPlan(meal('HEAL'), activeMeals, 90, limits, { hp: 70, maxHp: 115 }, 1000)).toMatchObject({
      instant: true,
      count: 1,
      max: 1,
      hp: 70,
      maxHp: 115,
    })
    expect(mealPlan(meal('HEAL'), [], 5, limits, { hp: 115, maxHp: 115 }, 1000).max).toBe(0)
    expect(mealPlan(meal('RESTORE_MP'), [], 1, limits)).toBeNull()
    expect(mealPlan(meal('REGEN_MP'), activeMeals, 1, limits).full).toBe(true)
    expect(mealPlan(meal('REGEN_HP'), [], 2, limits).after).toBe(36 * minute)
  })
  it('按整份续时，同名可续，标出随身品强度将被普通品质覆盖', () => {
    const rows = [active('PIE', 26), active('A', 1), active('B', 2)]
    expect(mealPlan(pie, rows, 2, limits)).toMatchObject({
      remaining: 26 * minute,
      added: 36 * minute,
      after: 62 * minute,
      max: 78,
      full: false,
      weaker: true,
    })
    expect(mealPlan(pie, [active('PIE', 1423)], 1, limits)).toMatchObject({ max: 0, count: 0, wait: minute })
    expect(mealPlan(pie, [active('PIE', 1422)], 3, limits)).toMatchObject({ max: 1, count: 1, after: 1440 * minute })
  })
  it('拦第四份不同料理并提示最早空位，不计入保养件和过期餐点', () => {
    const rows = [active('A', 3), active('B', 2), active('C', 9)]
    expect(mealPlan(pie, rows, 1, limits)).toMatchObject({ full: true, wait: 2 * minute, max: 0 })
    rows[0].kind = 'WEAR_GUARD'
    rows.push(active('D', 0))
    expect(mealPlan(pie, rows, 90, limits)).toMatchObject({ full: false, count: 80, max: 80 })
    expect(mealPlan(pie, [], 90, consumeLimits({ perUse: 7 }))).toMatchObject({ count: 7, max: 7 })
    expect(mealPlan({ ...pie, qty: 2 }, [], 15, limits).max).toBe(2)
  })
  it('议价按原价逐件结算，余额只算首件谈成，零头每件都可能兑现', () => {
    const row = { basePrice: 3, price: 5, bargainPremiumBp: 473, bargainRateBp: 6000, sellCarryBp: 0 }
    expect(bargainUnit(row)).toEqual({ hit: 4, chance: 14.19, miss: 2 })
    expect(bargainRange(row, 10)).toEqual({ low: 20, high: 50 })
    expect(bargainRange({ ...row, sellCarryBp: 9000 }, 1)).toEqual({ low: 2, high: 6 })
    expect(bargainRange({ ...row, sellCarryBp: 9000 }, 2)).toEqual({ low: 4, high: 11 })
    expect(bargainRange({ ...row, bargainRateBp: 10000 }, 10)).toEqual({ low: 40, high: 50 })
    expect(bargainRange({ ...row, bargainSaveBp: 3500 }, 10)).toEqual({ low: 30, high: 50 })
    expect(bargainRange({ ...row, bargainPremiumBp: 0 }, 10)).toEqual({ low: 20, high: 40 })
    expect(bargainRange({ ...row, bargainRateBp: 0 }, 10)).toEqual({ low: 20, high: 20 })
  })
  it('换物按批次合计交付、到货和结余', () => {
    expect(swapTotals({ qty: 43 }, { sourceQty: 3, targetQty: 2 }, 10)).toEqual({ give: 30, receive: 20, left: 13 })
  })
})

it('背包立即卖出仅用未安排的部分，排队换物可计入前面工作产出但不能预支手续费', () => {
  const item = {
    code: 'A',
    qty: 43,
    spare: 3,
    tailQty: 18,
    tailCoins: 80,
    directedSwap: [{ targetItemCode: 'B', sourceQty: 3, coins: 20 }],
  }
  expect(bagAvailability(item, { mode: 'SELL' }, 43, 43)).toMatchObject({ free: 3, reserved: 40, tail: null })
  const swap = { mode: 'CONVERT', targetItemCode: 'B' }
  expect(bagAvailability(item, swap, 14, 4)).toMatchObject({ free: 1, tail: 4, left: 6 })
  expect(bagAvailability({ ...item, spare: 0, tailQty: undefined }, swap, 14, 2)).toMatchObject({ free: 0, tail: null })
  expect(bagAvailability({ ...item, spare: 0, tailQty: 0 }, { mode: 'TRADE' }, 43, 2)).toMatchObject({ free: 0, tail: 0 })
})
