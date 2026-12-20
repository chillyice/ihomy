import { describe, it, expect } from 'vitest'
import { productUses, workSections } from './homesteadWorkList'

describe('工作分类', () => {
  const make = (code, kind, category = 'FOOD', level = 1) => ({ code, level, product: { category, buff: kind ? { kind } : null } })
  it('按成品作用分组，组内按等级排列，饮品和同效果的辅剂分开', () => {
    const mix = { ...make('MIX', null, 'PRODUCT'), stage: 'SECOND' }
    const rows = [
      make('POTION', 'SPEED', 'BOOSTER'),
      make('SOUP', 'HEAL'),
      make('CAKE', 'YIELD', 'FOOD', 13),
      make('TEA', 'SPEED', 'DRINK'),
      mix,
      make('FLOUR', null, 'PRODUCT'),
      make('BUN', 'YIELD'),
    ]
    const result = workSections(rows)
    expect(result.map((x) => [x.stage, x.rows.map((a) => a.code)])).toEqual([
      ['FIRST', ['FLOUR']],
      ['SECOND', ['MIX']],
      ['SPEED', ['TEA']],
      ['HEAL', ['SOUP']],
      ['YIELD', ['BUN', 'CAKE']],
      ['BOOSTER_SPEED', ['POTION']],
    ])
    expect(workSections(rows.map((x) => ({ ...x, state: 'MATERIALS' }))).map((x) => x.stage)).toEqual(result.map((x) => x.stage))
    expect(rows[0].code).toBe('POTION')
  })
  it('用真实配方概述产物用途，去掉同物、重复、拆解和战斗', () => {
    const use = (code, item) => ({ kind: 'action', def: { code, yields: [{ item }] } })
    const routes = { B: { uses: [use('RECYCLE_B', 'R'), use('S', 'B'), use('A', 'A'), use('A2', 'A'), use('C', 'C'), use('D', 'D')] } }
    expect(productUses('B', routes)).toEqual(['A', 'C'])
    expect(productUses('X', routes)).toEqual([])
  })
})
