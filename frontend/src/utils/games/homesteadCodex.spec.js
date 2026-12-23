import { describe, expect, it } from 'vitest'
import {
  canSellGear,
  bestSellByCode,
  codexCounts,
  codexEntries,
  codexGearMaterials,
  filterCodex,
  groupCodex,
  sellableGear,
} from './homesteadCodex.js'

const content = {
  items: [
    { code: 'PINE_TWIG', name: '松枝', nameEn: 'Pine Twig', category: 'MATERIAL', sellPrice: 2, tier: 1 },
    { code: 'PINE_RESIN', name: '松脂', nameEn: 'Pine Resin', category: 'RARE', sellPrice: 60, tier: 1 },
    { code: 'BREAD', name: '面包', nameEn: 'Bread', category: 'FOOD', sellPrice: 20, tier: 2 },
  ],
  tools: [{ code: 'T_WOOD', name: '拾柴斧', nameEn: 'Wood Axe', skill: 'WOOD' }],
  equipment: [
    { code: 'STRAW_HAT', name: '草帽', nameEn: 'Straw Hat', slot: 'HEAD', requireLevel: 1, material: 'PINE_TWIG' },
    { code: 'STRAW_HAT_ALT', name: '松针帽', nameEn: 'Needle Hat', slot: 'HEAD', requireLevel: 1, material: 'PINE_RESIN' },
    { code: 'IRON_SWORD', name: '铁剑', nameEn: 'Iron Sword', slot: 'WEAPON', requireLevel: 25 },
  ],
}
const state = {
  items: [
    { code: 'PINE_TWIG', qty: 12 },
    { code: 'BREAD', qty: 0 },
  ],
  tools: [{ code: 'T_WOOD', tier: 3 }],
  gear: [
    { id: 1, code: 'STRAW_HAT' },
    { id: 2, code: 'STRAW_HAT' },
  ],
}

describe('homestead codex entries', () => {
  it('同名改版装备只展示当前版本，仍持有的旧件单独保留', () => {
    const equipment = [
      { code: 'TIDE', name: '潮汐护符', source: 'DROP' },
      { code: 'R_TIDE', name: '潮汐护符', source: 'CRAFT', blueprintSource: 'REWARD:TIDE' },
      { code: 'UNIQUE', source: 'DROP' },
    ]
    expect(codexEntries({ equipment }, {}).map((x) => x.code)).toEqual(['R_TIDE', 'UNIQUE'])
    expect(codexEntries({ equipment }, { gear: [{ code: 'TIDE' }] })[0]).toMatchObject({ code: 'TIDE', oldReward: true, qty: 1 })
  })
  it('merges items, tools and equipment with owned state', () => {
    const rows = codexEntries(content, state)
    expect(rows.map((row) => row.key)).toEqual([
      'ITEM:PINE_TWIG',
      'ITEM:PINE_RESIN',
      'ITEM:BREAD',
      'TOOL:T_WOOD',
      'GEAR:STRAW_HAT',
      'GEAR:STRAW_HAT_ALT',
      'GEAR:IRON_SWORD',
    ])
    const byCode = Object.fromEntries(rows.map((row) => [row.code, row]))
    expect(byCode.PINE_TWIG).toMatchObject({ kind: 'ITEM', category: 'MATERIAL', qty: 12, owned: true })
    expect(byCode.BREAD).toMatchObject({ qty: 0, owned: false })
    expect(byCode.T_WOOD).toMatchObject({ kind: 'TOOL', category: 'TOOL', tier: 3, owned: true })
    expect(byCode.STRAW_HAT).toMatchObject({ kind: 'GEAR', category: 'GEAR', qty: 2, owned: true, tier: 1 })
    expect(byCode.STRAW_HAT).toMatchObject({ material: 'PINE_TWIG', materialName: '松枝' })
    expect(byCode.STRAW_HAT_ALT).toMatchObject({ material: 'PINE_RESIN', materialName: '松脂', owned: false, tier: 1 })
    // 没有材质的旧蓝本留空,筛选时不会被任何材质命中
    expect(byCode.IRON_SWORD).toMatchObject({ qty: 0, owned: false, material: '', materialName: '', tier: 3 })
  })

  it('lists gear materials present in the entries only', () => {
    const rows = codexEntries(content, state)
    expect(codexGearMaterials(rows)).toEqual([
      { code: 'PINE_TWIG', name: '松枝' },
      { code: 'PINE_RESIN', name: '松脂' },
    ])
    expect(codexGearMaterials([])).toEqual([])
  })

  it('counts totals and owned rows per kind', () => {
    expect(codexCounts(codexEntries(content, state))).toEqual({
      items: 3,
      tools: 1,
      gears: 3,
      ownedItems: 1,
      ownedTools: 1,
      ownedGears: 1,
    })
  })

  it('filters by tab and keyword', () => {
    const rows = codexEntries(content, state)
    expect(filterCodex(rows, 'RARE').map((row) => row.code)).toEqual(['PINE_RESIN'])
    expect(filterCodex(rows, 'GEAR').map((row) => row.code)).toEqual(['STRAW_HAT', 'STRAW_HAT_ALT', 'IRON_SWORD'])
    expect(filterCodex(rows, 'ALL', 'pine').map((row) => row.code)).toEqual(['PINE_TWIG', 'PINE_RESIN'])
    expect(filterCodex(rows, 'ALL', '铁剑').map((row) => row.code)).toEqual(['IRON_SWORD'])
    expect(filterCodex(rows, 'TOOL', '松')).toEqual([])
  })

  it('filters gear by material code', () => {
    const rows = codexEntries(content, state)
    expect(filterCodex(rows, 'GEAR', '', 'PINE_TWIG').map((row) => row.code)).toEqual(['STRAW_HAT'])
    expect(filterCodex(rows, 'GEAR', '', 'PINE_RESIN').map((row) => row.code)).toEqual(['STRAW_HAT_ALT'])
    // 材质选「全部」时不过滤,装备页签仍列全量(下拉默认值就是 ALL)
    expect(filterCodex(rows, 'GEAR', '', 'ALL').map((row) => row.code)).toEqual(['STRAW_HAT', 'STRAW_HAT_ALT', 'IRON_SWORD'])
    // 材质条件只命中有该材质的装备,物品/工具即使编码相同也不会被筛进来
    expect(filterCodex(rows, 'ALL', '', 'PINE_TWIG').map((row) => row.key)).toEqual(['GEAR:STRAW_HAT'])
  })

  it('groups in category order with tools and gear last', () => {
    const groups = groupCodex(codexEntries(content, state))
    expect(groups.map((group) => group.category)).toEqual(['MATERIAL', 'RARE', 'FOOD', 'TOOL', 'GEAR'])
    expect(groups.at(-1).rows).toHaveLength(3)
  })

  it('tolerates empty content and state', () => {
    expect(codexEntries(null, null)).toEqual([])
    expect(groupCodex(filterCodex([], 'ALL', ''))).toEqual([])
    expect(codexCounts([])).toEqual({ items: 0, tools: 0, gears: 0, ownedItems: 0, ownedTools: 0, ownedGears: 0 })
  })
})

describe('homestead gear sell reference', () => {
  it('keeps the best sell price per blueprint', () => {
    const rows = bestSellByCode([
      { code: 'STRAW_HAT', sellPrice: 30 },
      { code: 'STRAW_HAT', sellPrice: 204 },
      { code: 'IRON_SWORD', sellPrice: 0 },
      { sellPrice: 999 },
    ])
    expect(rows).toEqual({ STRAW_HAT: 204 })
    expect(bestSellByCode(null)).toEqual({})
  })

  it('only values gear that can actually be sold', () => {
    const gear = [
      { sellPrice: 30 },
      { sellPrice: 45 },
      { sellPrice: 60, wornSlot: 'HEAD' },
      { sellPrice: 90, locked: true },
      { sellPrice: 120, pending: '升品中' },
      { sellPrice: 0 },
    ]
    const rows = sellableGear(gear)
    expect(gear.filter(canSellGear)).toEqual(gear.slice(0, 2))
    expect(rows).toEqual({ count: 2, coins: 75 })
    expect(sellableGear([])).toEqual({ count: 0, coins: 0 })
  })
})
