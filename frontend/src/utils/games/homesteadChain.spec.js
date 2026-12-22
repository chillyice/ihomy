import { describe, expect, it } from 'vitest'
import { guideTarget, itemRoutes } from './homesteadItems'
import { baseMaterials, chainGroups, chainIndex, chainView, processOf, roundQty } from './homesteadChain'

// 与 content/homestead/*.json 同形的极小蓝本:一条采集 → 一条加工 → 一条再加工
const content = {
  items: [
    { code: 'WHEAT', category: 'MATERIAL', sellPrice: 2 },
    { code: 'FLOUR', category: 'PRODUCT', sellPrice: 6 },
    { code: 'BREAD', category: 'FOOD', sellPrice: 12 },
    { code: 'ESSENCE_FARM', category: 'MATERIAL' },
    { code: 'GEM_A1', category: 'PRODUCT' },
    { code: 'GEM_A2', category: 'PRODUCT' },
    { code: 'RELIC', category: 'RARE' },
  ],
  actions: [
    { code: 'GROW_WHEAT', skill: 'FARM', level: 1, seconds: 5, inputs: [], yields: [{ item: 'WHEAT', qty: 2 }] },
    {
      code: 'MILL_FLOUR',
      skill: 'MILL',
      level: 1,
      seconds: 8,
      inputs: [{ item: 'WHEAT', qty: 3 }],
      yields: [{ item: 'FLOUR', qty: 2 }],
      essence: { item: 'ESSENCE_FARM', ppm: 120 },
    },
    {
      code: 'BAKE_BREAD',
      skill: 'COOKING',
      level: 1,
      seconds: 10,
      inputs: [{ item: 'FLOUR', qty: 1 }],
      yields: [
        { item: 'BREAD', qty: 2 },
        { item: 'FLOUR', qty: 1 },
      ],
    },
    { code: 'PICK_RELIC', skill: 'FORAGE', level: 1, seconds: 4, inputs: [], yields: [], rares: [{ item: 'RELIC', qty: 1 }] },
  ],
  gems: [
    {
      code: 'GEM_A1',
      tier: 1,
      craft: { skill: 'CRAFT', coins: 100, perMs: 10000, materials: [{ item: 'WHEAT', qty: 2 }], gems: [] },
    },
    {
      code: 'GEM_A2',
      tier: 2,
      craft: { skill: 'CRAFT', coins: 200, perMs: 20000, materials: [{ item: 'FLOUR', qty: 1 }], gems: [{ code: 'GEM_A1', qty: 3 }] },
    },
  ],
}

describe('chain index', () => {
  it('keeps each discovery meter once, links its job, and never promises guaranteed rare output', () => {
    const actions = [
      ['CLOUD', 100, 'T9'],
      ['ROOT', 100, 'T9'],
      ['HERBS', 120, 'M120'],
      ['FEAST', 140, 'M140'],
    ].map(([code, level, key]) => ({ code, skill: 'FORAGE', level, discoveries: [{ item: 'LOTUS', key }], essence: { item: 'SPIRIT' } }))
    const defs = { items: [{ code: 'LOTUS' }, { code: 'SPIRIT' }], actions }
    const guide = itemRoutes(defs)
    expect(guide.LOTUS.sources.map(guideTarget)).toEqual(
      ['CLOUD', 'HERBS', 'FEAST'].map((action) => ({ type: 'skill', code: 'FORAGE', action })),
    )
    expect(guide.SPIRIT.sources.map(guideTarget)).toEqual([{ type: 'skill', code: 'FORAGE' }])
    const index = chainIndex(defs)
    expect(index.routes.SPIRIT.sources).toHaveLength(1)
    expect(index.routes.SPIRIT.sources[0].actions).toHaveLength(4)
    expect(chainView(index, 'LOTUS').up.others.map((row) => row.level)).toEqual([100, 120, 140])
    expect(chainView(index, 'LOTUS').up.blocks).toHaveLength(0)
  })

  it('links each auxiliary material only to the harvest target that actually drops it', () => {
    const targets = ['A', 'B'].map((item) => ({ item, action: 'G2_WOOD_T1_' + item }))
    const actions = targets.map((target) => ({ code: target.action, skill: 'WOOD', yields: [{ item: target.item, qty: 4 }] }))
    const index = chainIndex({
      items: targets.map(({ item }) => ({ code: item, category: 'MATERIAL' })),
      actions: [{ code: 'AUX', skill: 'WOOD', yields: actions.flatMap((action) => action.yields) }],
      production: { gatheringJobs: [{ code: 'AUX', targets }], compatibilityActions: actions },
    })
    for (const target of targets) {
      const [source] = index.producers.get(target.item)
      expect(source.code).toBe(target.action)
      expect(source.outputs.map((output) => output.item)).toEqual([target.item])
    }
  })

  it('keeps both recipe directions and adds gems, essences, swaps and redeems', () => {
    const withExtras = {
      ...content,
      items: content.items.map((item) =>
        item.code === 'BREAD'
          ? { ...item, redeemTargets: ['FLOUR'], swapPool: ['FLOUR'] }
          : item.code === 'FLOUR'
            ? { ...item, redeemTargets: [], swapPool: [] }
            : item,
      ),
    }
    const index = chainIndex(withExtras)
    // 面包工序本身就副产面粉,所以面粉有两条配方
    expect(index.producers.get('FLOUR').map((one) => one.code)).toEqual(['MILL_FLOUR', 'BAKE_BREAD'])
    expect(index.consumers.get('FLOUR').map((one) => one.code)).toEqual(['BAKE_BREAD', 'GEM_A2'])
    // 精华:任意一门技能的工作都算来源,聚合成一条
    const essence = index.routes.ESSENCE_FARM.sources.find((one) => one.kind === 'essence')
    expect(essence.skill).toBe('MILL')
    expect(essence.actions.map((one) => one.code)).toEqual(['MILL_FLOUR'])
    // 宝石:合成配方既进产物来源,也进原料去向
    expect(index.producers.get('GEM_A1').map((one) => one.code)).toEqual(['GEM_A1'])
    expect(index.consumers.get('WHEAT').map((one) => one.code)).toEqual(['MILL_FLOUR', 'GEM_A1'])
    expect(index.producers.get('GEM_A2')[0].inputs).toEqual([
      { item: 'FLOUR', qty: 1 },
      { item: 'GEM_A1', qty: 3 },
    ])
    // 兑换与换物:两个方向都要能查到
    expect(index.routes.FLOUR.sources).toContainEqual(expect.objectContaining({ kind: 'redeem' }))
    expect(index.routes.BREAD.uses).toContainEqual(expect.objectContaining({ kind: 'redeem' }))
    expect(index.routes.FLOUR.sources).toContainEqual(expect.objectContaining({ kind: 'swap' }))
    expect(index.routes.BREAD.uses).toContainEqual(expect.objectContaining({ kind: 'swap' }))
  })

  it('normalizes a gem recipe to the same process shape as an action', () => {
    const process = processOf({ kind: 'gem', def: content.gems[1] })
    expect(process).toMatchObject({ kind: 'gem', skill: 'CRAFT', level: 2, seconds: 20 })
    expect(process.outputs).toEqual([{ item: 'GEM_A2', qty: 1 }])
  })
})

describe('chain view', () => {
  const index = chainIndex(content)

  it('expands upstream to base materials with per-parent quantities', () => {
    const view = chainView(index, 'BREAD')
    const mill = view.up.blocks[0]
    expect(mill.process.code).toBe('BAKE_BREAD')
    expect(mill.related).toBe(2)
    // 每做 2 份面包消耗 1 份面粉 → 每 1 份面包 0.5 份
    expect(mill.rows[0]).toMatchObject({ type: 'item', code: 'FLOUR', qty: 0.5, depth: 0 })
    const recipe = mill.rows.find((row) => row.type === 'recipe')
    expect(recipe.process.code).toBe('MILL_FLOUR')
    // 每 1 份面粉要 1.5 份小麦,折到面包是 0.75
    const wheat = mill.rows.find((row) => row.type === 'item' && row.code === 'WHEAT')
    expect(wheat.qty).toBe(0.75)
    // 小麦再往上是一块空的采集配方(只有工序标题)
    const grow = mill.rows.find((row) => row.type === 'recipe' && row.process.code === 'GROW_WHEAT')
    expect(grow.depth).toBeGreaterThan(recipe.depth)
  })

  it('expands downstream to what the item becomes', () => {
    const view = chainView(index, 'FLOUR')
    const bake = view.down.blocks.find((block) => block.process.code === 'BAKE_BREAD')
    expect(bake.related).toBe(1)
    expect(bake.rows[0]).toMatchObject({ type: 'item', code: 'BREAD', qty: 2 })
    // 同一道工序里回流的面粉按回环截断,不再无限展开
    expect(bake.rows).toContainEqual(expect.objectContaining({ type: 'item', code: 'FLOUR', cycle: true }))
  })

  it('keeps non-recipe links out of the tree', () => {
    const view = chainView(index, 'RELIC')
    expect(view.up.blocks).toEqual([])
    expect(view.up.others.map((one) => one.kind)).toEqual(['rare'])
  })

  it('totals base materials along the first recipe of each item', () => {
    // 1 份面包 = 0.5 份面粉 = 0.75 份小麦,小麦由种植产出(无投入)
    expect(baseMaterials(index, 'BREAD')).toEqual([{ code: 'WHEAT', qty: 0.75 }])
  })
})

describe('chain diagram', () => {
  const skills = { FARM: { kind: 'GATHER' }, MILL: { kind: 'PROCESS' } }
  const index = chainIndex(content)

  it('groups direct materials and outputs, keeping detailed recipes behind their own group', () => {
    const wheat = chainView(index, 'WHEAT')
    const [gather] = chainGroups(wheat, 'up', skills)
    expect(gather.kind).toBe('gather')
    expect(gather.nodes).toMatchObject([{ kind: 'process', process: { code: 'GROW_WHEAT' }, related: 2 }])
    const [make, sell] = chainGroups(wheat, 'down', skills)
    expect(make.kind).toBe('make')
    expect(make.nodes).toMatchObject([
      { code: 'FLOUR', qty: 0.67 },
      { code: 'GEM_A1', qty: 0.5 },
    ])
    expect(make.recipes[0].rows.some((row) => row.code === 'BREAD')).toBe(true)
    expect(sell.kind).toBe('sell')
    const bread = chainView(index, 'BREAD', { maxRows: 0 })
    expect(chainGroups(bread, 'up', skills)[0].nodes).toMatchObject([{ kind: 'item', code: 'FLOUR', qty: 0.5 }])
  })

  it('keeps directed barter and redemption separate and lists only the actual counterpart once', () => {
    const offer = { targetItemCode: 'B', sourceQty: 3, targetQty: 2, coins: 20 }
    const content = {
      items: [
        { code: 'A', swapPool: ['A', 'B', 'B', 'C'], directedSwap: [offer] },
        { code: 'B', swapPool: ['D'], redeemTargets: ['A', 'A'] },
        { code: 'C', redeemTargets: ['B'] },
        { code: 'D' },
      ],
    }
    const view = chainView(chainIndex(content), 'B')
    const up = chainGroups(view, 'up')
    expect(up).toMatchObject([
      { kind: 'swap', nodes: [{ code: 'A', offer }] },
      { kind: 'redeem', nodes: [{ code: 'C' }] },
    ])
    expect(chainGroups(view, 'down')).toMatchObject([
      { kind: 'redeem', nodes: [{ code: 'A' }] },
      { kind: 'swap', nodes: [{ code: 'D' }] },
    ])
    expect(chainGroups(chainView(chainIndex(content), 'A'), 'down')[0].nodes.map((node) => node.code)).toEqual(['B', 'C'])
  })

  it('keeps drops and services out of manufacturing and leaves missing sides empty', () => {
    expect(chainGroups(chainView(index, 'RELIC'), 'up')).toMatchObject([{ kind: 'rare' }])
    expect(chainGroups(chainView(index, 'RELIC'), 'down')).toEqual([])
    const ticket = chainView(chainIndex({ items: [{ code: 'TICKET', serviceSkill: 'TRADE', buff: {} }] }), 'TICKET')
    expect(chainGroups(ticket, 'up')).toMatchObject([{ kind: 'find' }])
    expect(chainGroups(ticket, 'down', {}, [{ code: 'HAT' }]).map((group) => group.kind)).toEqual(['findUse', 'compatible', 'consume'])
  })
})

describe('chain quantity', () => {
  it('rounds only fractions and keeps whole numbers clean', () => {
    expect(roundQty(2)).toBe(2)
    expect(roundQty(2 / 3)).toBe(0.67)
    expect(roundQty(0.5)).toBe(0.5)
    expect(roundQty('x')).toBe(0)
  })
})
