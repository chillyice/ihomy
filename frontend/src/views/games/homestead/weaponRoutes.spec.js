import { describe, it, expect } from 'vitest'
import { armament, weaponRoute, inheritedPieces } from './weaponRoutes'
const rows = [
  ['other', 13],
  ['base', 13],
  ['aim', 25, 'A', 'base'],
  ['multi', 25, 'B', 'base'],
  ['aim2', 50, 'A', 'aim'],
  ['multi2', 50, 'B', 'multi'],
].map(([code, requireLevel, branch, previousGear]) => ({ code, row: { code, requireLevel, branch, previousGear } }))
describe('打造分支', () => {
  it('首件可看两种分支，高阶可返回同线低阶或换线', () => {
    const route = (index) => weaponRoute(rows, rows[index].row).map((r) => r.code)
    expect(route(0)).toEqual([])
    expect(route(1)).toEqual(['base', 'aim', 'multi'])
    expect(route(4)).toEqual(['base', 'aim', 'multi', 'aim2'])
    expect(route(5)).toEqual(['base', 'aim', 'multi', 'multi2'])
    expect(armament({ attackType: 'CROSSBOW' }).twoHanded).toBe(false)
  })
  it('主线自身也有多档时，不隐藏中途另开的分支', () => {
    const hammers = rows.map((item) => ({
      ...item,
      row: { ...item.row, branch: ['other', 'base', 'aim', 'aim2'].includes(item.code) ? 'hammer' : item.row.branch },
    }))
    expect(weaponRoute(hammers, hammers[1].row).map((r) => r.code)).toContain('multi')
  })
  it('只允许明确指定未占用的前件', () => {
    const item = { code: 'aim', id: 10 }
    const occupied = ['locked', 'reservedForMerge', 'wornSlot', 'hasAffixes', 'pending', 'inSavedLoadout']
    expect(inheritedPieces([item, ...occupied.map((key) => ({ ...item, [key]: true })), { code: 'multi' }], 'aim')).toEqual([item])
  })
})
