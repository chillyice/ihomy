import { describe, it, expect } from 'vitest'
import {
  plannedRuns,
  supplySequence,
  queuePortion,
  plannedMaterials,
  queueAdmission,
  materialPlan,
  batchEstimate,
  supplyGoal,
} from './homesteadPlan'
import { equipmentSources, guideTarget, itemRoutes, patternRoutes, skillBookSources, monsterBooks } from './homesteadItems'

const make = (item, qty = 1) => ({ item, qty })
const source = (code, skill, output, inputs = [], params = {}) => ({ code, skill, yields: [output], inputs, level: 1, ...params })
const actions = [
  source('G2_FIELD_ALL', 'FARM', make('BEAN', 50), [], { gatherAll: true }),
  source('G2_FIELD', 'FARM', make('BEAN', 4)),
  source('P2_FLOUR', 'COOKING', make('FLOUR', 4), [make('BEAN', 2)]),
  source('G2_PEA', 'FARM', make('PEA', 8)),
]
const inputs = [make('FLOUR', 2), make('PEA')]
const routes = itemRoutes({ items: ['BEAN', 'FLOUR', 'PEA'].map((code) => ({ code })), actions })
describe('图样和技能书来源', () => {
  it('合并成品直达图样，原有奖励装能找到对应新版，任务孤品不跳空工坊', () => {
    const gear = { source: 'MERGE', blueprintType: 'MERGE', blueprintCode: 'BP_PAIR', blueprintSource: 'TRAIL', craftSkill: 'CRAFT' }
    expect(equipmentSources(gear)).toEqual([{ key: 'remake.merge', target: { type: 'blueprint', code: 'BP_PAIR' } }])
    expect(equipmentSources({ source: 'DROP', code: 'HAT' }, [{ blueprintCode: 'BP_R_HAT', blueprintSource: 'REWARD:HAT' }])).toMatchObject(
      [{ target: { type: 'blueprint', code: 'BP_R_HAT' } }],
    )
    expect(equipmentSources({ source: 'TASK' })).toMatchObject([{ target: { code: 'QUEST' } }])
  })
  it('基础配方直达工坊，未学珍品还能查来源', () => {
    const gear = { blueprintCode: 'BP_HAT', blueprintSource: 'BASIC', code: 'HAT', craftSkill: 'SEWING', craft: {} }
    expect(equipmentSources(gear)).toMatchObject([{ target: { output: 'HAT', code: 'SEWING' } }])
    expect(equipmentSources({ ...gear, blueprintSource: 'EXPEDITION' })).toMatchObject([
      { target: { code: 'BP_HAT' } },
      { target: { code: 'SEWING' } },
    ])
  })
  it('各图样能回到对应章、地图、首领或兑换页', () => {
    expect(patternRoutes({ source: 'TRAIL', output: 'TRAIL_WOOD_PAIR' })).toMatchObject([{ skill: 'WOOD', step: 3 }])
    expect(patternRoutes({ source: 'WILD', output: 'WILD_GEAR_7' })).toMatchObject([{ map: 1, enemy: undefined }])
    expect(patternRoutes({ source: 'WILD', output: 'WILD_GEAR_7', unlocked: true })).toMatchObject([{ map: 1, enemy: 6 }])
    expect(patternRoutes({ source: 'BATTLE_CHALLENGE' })).toMatchObject([{ code: 'DUNGEON', monster: 'HUNT_BOSS_4' }])
    expect(patternRoutes({ source: 'RIVER', output: 'RIVER_KILN' })).toEqual([
      { type: 'pane', code: 'RIVER', label: 'tabRiver', focus: 'KILN' },
    ])
    expect(patternRoutes({ source: 'TASK_BRACER' })).toMatchObject([{ code: 'QUEST' }])
    expect(patternRoutes({ source: 'SURVEY' })).toMatchObject([{ code: 'EXPLORE' }])
    const content = {
      dungeons: [
        { code: 'LOW', boss: 'RABBIT', tier: 1 },
        { code: 'HIGH', boss: 'TIGER', tier: 4 },
      ],
      findRates: { clear: { HIGH: { NORMAL: 15000 } } },
      regions: [
        { code: 'RIDGE', gearPool: ['HAT'] },
        { code: 'LAKE', gearPool: ['BOW'] },
      ],
      shops: [
        { code: 'WOOD', kind: 'CHEST', patternPpm: 0, gearRolls: 0 },
        { code: 'IRON', kind: 'CHEST', patternPpm: 30000, gearRolls: 1 },
      ],
    }
    expect(patternRoutes({ source: 'REWARD:HAT', rewardTier: 9 }, content)).toMatchObject([
      { code: 'EXPLORE', focus: 'RIDGE' },
      { code: 'SHOP', focus: 'IRON' },
    ])
    expect(patternRoutes({ source: 'REWARD:SWORD', rewardTier: 4 }, content)).toMatchObject([
      { code: 'DUNGEON', map: 'HIGH', monster: 'TIGER' },
      { code: 'SHOP', focus: 'IRON' },
    ])
    expect(patternRoutes({ source: 'BASIC' })).toEqual([])
  })
  it('按书反查具体怪物和箱子，普通、首领、深处和奇境各用对应概率', () => {
    const bird = { code: 'BIRD', battle: { books: ['BOOK_A', 'BOOK_B'] } }
    const boss = { code: 'BOAR', battle: { books: ['BOOK_C'] } }
    const map = { code: 'HUNT_1', monsters: ['BIRD'], boss: 'BOAR' }
    const findRates = { battle: { NORMAL: { normal: 5000, boss: 20000 }, HARD: { deep: 16001, deepBoss: 40000 } } }
    expect(skillBookSources({})).toEqual({})
    const sources = skillBookSources({
      findRates,
      monsters: [bird, boss],
      dungeons: [map],
      wildIndex: [{ id: 2, foes: [{ id: 9, books: ['BOOK_B'], bookPpm: 5000 }] }],
      shops: [
        { code: 'BOX', kind: 'CHEST', books: ['BOOK_C'], bookPpm: 10000 },
        { code: 'NOT_BOX', kind: 'ITEM', books: ['BOOK_A'], bookPpm: 10000 },
      ],
    })
    expect(sources.BOOK_A).toMatchObject([{ ppm: 2500, target: { monster: 'BIRD', map: 'HUNT_1' } }])
    expect(sources.BOOK_B).toMatchObject([{ ppm: 2500 }, { ppm: 5000, target: { type: 'wild', map: 2, enemy: 9 } }])
    expect(sources.BOOK_C).toMatchObject([
      { ppm: 20000, target: { monster: 'BOAR' } },
      { ppm: 10000, target: { focus: 'BOX' } },
    ])
    expect(monsterBooks(bird, { ...map, deep: true }, 'BIRD', findRates, 'HARD').map((row) => row.ppm)).toEqual([8000, 8000])
    expect(monsterBooks(boss, { ...map, deep: true }, 'BOAR', findRates, 'HARD')[0].ppm).toBe(40000)
  })
})

describe('配方和备料', () => {
  it('副本掉落保留地图和敌人，首领不混入单挑目标，普通与稀有来源都可直达', () => {
    const index = itemRoutes({
      items: [{ code: 'FUR' }, { code: 'CLAW' }],
      monsters: [
        { code: 'WOLF', battle: { name: '狼' }, yields: [make('FUR')] },
        { code: 'KING', battle: { name: '狼王' }, rares: [make('CLAW')] },
      ],
      dungeons: [{ code: 'FOREST', monsters: ['WOLF'], boss: 'KING' }],
    })
    expect(guideTarget(index.FUR.sources[0])).toEqual({ type: 'pane', code: 'DUNGEON', map: 'FOREST', monster: 'WOLF' })
    expect(guideTarget(index.CLAW.sources[0])).toMatchObject({ map: 'FOREST', monster: 'KING' })
  })
  it('船坞整期、手札和场地按整份用量追溯，保留返回位置，不固化旧库存', () => {
    const goal = supplyGoal('RIVER', '乌篷船坞', { FLOUR: 10, PEA: 1 }, { tab: 'quay', skill: 'WOOD', step: 2 })
    const yard = supplyGoal(
      'YARD',
      '场地',
      [
        { item: 'FLOUR', qty: 10, have: 10 },
        { item: 'PEA', qty: 1 },
      ],
      'SITE',
    )
    expect(yard.inputs).toEqual(goal.inputs)
    expect(goal.focus.step).toBe(2)
    const supply = (inventory) => materialPlan(goal.inputs, goal.runs, inventory, routes).steps
    expect(supply({ FLOUR: 1, PEA: 1, BEAN: 6 })).toMatchObject([{ item: 'FLOUR', runs: 3 }])
    expect(supply({ FLOUR: 13, PEA: 1 })).toEqual([])
  })
  it('按整个订单倒推，优先减库存，定向采集不使用随机产出', () => {
    const inventory = { PEA: 5, BEAN: 1 }
    const plan = materialPlan(inputs, 5, inventory, routes)
    expect(plan.bill).toEqual([
      { item: 'FLOUR', qty: 10, have: 0, missing: 10 },
      { item: 'PEA', qty: 5, have: 5, missing: 0 },
    ])
    expect(plan.steps.map((r) => [r.action.code, r.missing, r.runs])).toEqual([
      ['G2_FIELD', 5, 2],
      ['P2_FLOUR', 10, 3],
    ])
    expect(inventory).toEqual({ PEA: 5, BEAN: 1 })
    expect(materialPlan(inputs, 5, { FLOUR: 10, PEA: 8 }, routes)).toMatchObject({ available: 5, steps: [] })
  })
  it('直系材料与中间步骤争用同种库存时不能重复计入', () => {
    const plan = materialPlan([make('FLOUR', 5), make('BEAN', 2)], 1, { BEAN: 3 }, routes)
    expect(plan.steps[0]).toMatchObject({ item: 'BEAN', missing: 3, runs: 1 })
  })
  it('沿用旧料优先折算并合并共用的材料和余料', () => {
    const legacy = { ...make('FLOUR', 2), legacyItem: 'OLD', legacyQty: 1 }
    const plan = materialPlan([legacy, legacy], 2, { OLD: 2, FLOUR: 1 }, routes)
    expect(plan.bill).toEqual([
      { item: 'OLD', qty: 2, have: 2, missing: 0 },
      { item: 'FLOUR', qty: 4, have: 1, missing: 3 },
    ])
    const mix = itemRoutes({
      items: ['B', 'C', 'FLOUR', 'BEAN'].map((code) => ({ code })),
      actions: [
        ...actions,
        source('MIX_B', 'COOKING', make('B'), [make('FLOUR')]),
        source('MIX_C', 'COOKING', make('C'), [make('FLOUR', 3)]),
      ],
    })
    expect(materialPlan([make('B'), make('C')], 1, {}, mix).steps.find((s) => s.item === 'FLOUR').runs).toBe(1)
  })
  it('未知、回收、概率来源和环路止于图鉴，未解锁的步骤仍提示门槛', () => {
    const alt = itemRoutes({
      items: ['A', 'B', 'C'].map((code) => ({ code })),
      actions: [
        source('A', 'COOKING', make('A'), [make('B')]),
        source('B', 'COOKING', make('B'), [make('A')]),
        source('RECYCLE_C', 'SALVAGE', make('C')),
      ],
    })
    const plan = materialPlan([make('A'), make('C'), make('D')], 1, {}, alt)
    expect(
      plan.steps
        .filter((s) => s.state === 'GUIDE')
        .map((s) => s.item)
        .sort(),
    ).toEqual(['A', 'C', 'D'])
    expect(materialPlan(inputs, 1, {}, routes, () => 'LOCKED').steps.every((s) => s.state === 'LOCKED')).toBe(true)
  })
  it('同门手艺与跨门手艺均能打开准确工作，制造定位对应蓝本', () => {
    expect(guideTarget({ kind: 'action', def: actions[2] })).toEqual({ type: 'skill', code: 'COOKING', action: 'P2_FLOUR' })
    expect(guideTarget({ kind: 'craft', def: { craftSkill: 'SMITH', code: 'KNIFE' } })).toMatchObject({
      type: 'skill',
      code: 'SMITH',
      output: 'KNIFE',
    })
  })
  it('按队尾预估备料，承认在途产出，不重复使用已经排给上一单的材料', () => {
    const queue = [{ action: 'P2_FLOUR', times: 3, done: 1 }]
    const stock = { BEAN: 4, PEA: 4 }
    const plan = plannedMaterials(inputs, 4, stock, routes, undefined, {}, queue, { BEAN: 0, FLOUR: 8 })
    expect(plan.available).toBe(0)
    expect(plan.atTail).toBe(4)
    expect(plan.bill[0]).toMatchObject({ have: 0, atTail: 8, missing: 8 })
    expect(plan.steps[0]).toMatchObject({ pending: 2, remaining: 0, covered: true })
    expect(stock).toEqual({ BEAN: 4, PEA: 4 })
    const later = plannedMaterials(inputs, 4, stock, routes, undefined, {}, queue, { BEAN: 0, FLOUR: 2, PEA: 1 })
    expect(later.atTail).toBe(1)
    expect(later.steps.find((step) => step.item === 'FLOUR')).toMatchObject({ tailMissing: 6, remaining: 2 })
    expect(later.steps.find((step) => step.item === 'PEA')).toMatchObject({ missing: 0, tailMissing: 3, remaining: 1 })
    expect(later.steps.find((step) => step.item === 'BEAN')).toMatchObject({ tailMissing: 4, remaining: 1 })
  })
  it('先原料、再加工、最后成品，排整单不能越过等级、空位和随机来源限制', () => {
    const row = { code: 'CAKE', name: '饼', state: 'MATERIALS' }
    const plan = plannedMaterials(inputs, 3, {}, routes, undefined, {}, [], null)
    const result = supplySequence(row, 3, plan, 0, 4)
    expect(result.jobs.map((j) => [j.actionCode, j.times])).toEqual([
      ['G2_FIELD', 1],
      ['P2_FLOUR', 2],
      ['G2_PEA', 1],
      ['CAKE', 3],
    ])
    expect(result.fits).toBe(true)
    expect(supplySequence(row, 3, plan, 0, 3).fits).toBe(false)
    expect(supplySequence(row, 3, plan, 1, 5)).toBeNull()
    expect(supplySequence({ ...row, state: 'LOCKED' }, 3, plan, 0, 5)).toBeNull()
    expect(supplySequence(row, 0, plan, 0, 5)).toBeNull()
    const partlyReady = plannedMaterials(inputs, 3, {}, routes, undefined, {}, [], { BEAN: 4, PEA: 8 })
    expect(supplySequence(row, 3, partlyReady, 1, 3).jobs.map((j) => j.actionCode)).toEqual(['P2_FLOUR', 'CAKE'])
    plan.steps[0].action = null
    expect(supplySequence(row, 3, plan, 0, 5)).toBeNull()
  })
  it('按剩余空位分段备料，补排时扣掉在途材料，预设只留给最后的成品', () => {
    const row = { code: 'CAKE', name: '饼', state: 'MATERIALS' }
    const plan = plannedMaterials(inputs, 3, {}, routes, undefined, {}, [], null)
    const sequence = supplySequence(row, 3, plan, 0, 2)
    const first = queuePortion(sequence, 3)
    expect(first.jobs.map((j) => j.actionCode)).toEqual(['G2_FIELD', 'P2_FLOUR'])
    expect(first).toMatchObject({ complete: false, outfit: null })
    expect(sequence.jobs).toHaveLength(4)
    expect(queuePortion({ ...sequence, free: 0 }, 3)).toBeNull()
    expect(queuePortion({ ...sequence, free: 1 }, 3)).toMatchObject({ jobs: [{ actionCode: 'G2_FIELD' }], outfit: null })
    const after = plannedMaterials(inputs, 3, {}, routes, undefined, {}, [], { FLOUR: 8 })
    const rest = queuePortion(supplySequence(row, 3, after, 1, 3), 3)
    expect(rest).toMatchObject({ complete: true, outfit: 3, jobs: [{ actionCode: 'G2_PEA' }, { actionCode: 'CAKE', times: 3 }] })
  })
  it('前置材料齐全才允许有限接续单，不能据此提前开工或绕开等级与建筑', () => {
    expect(queueAdmission('MATERIALS', 4, 4)).toEqual({ allowed: true, check: true })
    for (const state of ['LOCKED', 'BUILDING']) expect(queueAdmission(state, 1, 9).allowed).toBe(false)
    expect(queueAdmission('MATERIALS', 0, 4).allowed).toBe(false)
    expect(queueAdmission('MATERIALS', 1, null).allowed).toBe(false)
    expect(queueAdmission('READY', 6, 4).allowed).toBe(false)
    expect(queueAdmission('READY', 0, 0).allowed).toBe(false)
    expect(queueAdmission('READY', 1, null)).toEqual({ allowed: true, check: false })
  })
  it('按服务器效率推算执行次数、每次份额产出和耗时，不把随机池当作必得', () => {
    const job = { outputs: [{ qty: 4, qtyMax: 8 }], inputs: [], perMs: 3000 }
    const preview = { efficiencyBp: 15000, yieldBp: 500 }
    expect(batchEstimate(job, 2, preview)).toMatchObject({ minMs: 6000, maxMs: 6000, outputs: [{ qty: 16, qtyMax: 54 }] })
    expect(batchEstimate({ ...job, gatherAll: true }, 2, preview).outputs).toEqual([])
    expect(batchEstimate({ ...job, inputs }, 5, preview)).toMatchObject({
      minMs: 15000,
      maxMs: 15000,
      estimatedMs: 15000,
      outputs: [{ qty: 40, qtyMax: 120 }],
    })
    expect(batchEstimate(job, 0, preview)).toBeNull()
  })
})

it('备料按服务端等级保底放大每次执行的份额，加工同样多耗料多出产', () => {
  const wood = { code: 'YANG', skill: 'WOOD', level: 13, yields: [{ item: 'WOOD', qty: 4 }], inputs: [] }
  const board = { code: 'SAW', skill: 'CRAFT', level: 1, yields: [{ item: 'BOARD', qty: 3 }], inputs: [{ item: 'WOOD', qty: 6 }] }
  const routes = { WOOD: { sources: [{ kind: 'action', def: wood }] }, BOARD: { sources: [{ kind: 'action', def: board }] } }
  const floors = { WOOD: { 13: 2 }, CRAFT: { 1: 3 } }
  const plan = materialPlan(
    [
      { item: 'WOOD', qty: 113 },
      { item: 'BOARD', qty: 20 },
    ],
    1,
    {},
    routes,
    undefined,
    floors,
  )
  // 木板每次执行产 3×3=9 件、耗 6×3=18 木料；缺口 20 件需 3 次执行、54 木料，连直系共缺 167 木料。
  expect(plan.steps).toMatchObject([
    { item: 'WOOD', missing: 167, runs: 21 },
    { item: 'BOARD', missing: 20, runs: 3 },
  ])
  expect(materialPlan([{ item: 'WOOD', qty: 113 }], 1, {}, routes, undefined, floors).steps[0].runs).toBe(15)
  // 目标动作自身效率 2 份/次时，一次执行按 2 份备料，可用执行次数也按份额折算。
  const own = { item: 'BOARD', skill: 'CRAFT', level: 1, yields: [{ item: 'BOARD', qty: 3 }], inputs: [] }
  const ownRoutes = { BOARD: { sources: [{ kind: 'action', def: own }] } }
  const doubled = materialPlan([{ item: 'WOOD', qty: 6 }], 1, { WOOD: 12 }, ownRoutes, undefined, { WOOD: { 13: 2 } }, 2)
  expect(doubled.bill).toEqual([{ item: 'WOOD', qty: 12, have: 12, missing: 0 }])
  expect(doubled.available).toBe(1)
  expect(materialPlan([{ item: 'WOOD', qty: 6 }], 1, { WOOD: 24 }, ownRoutes, undefined, {}, 2).available).toBe(2)
})

it('同名在途单累计剩余量，不占用真实库存，旧连锁工单不参加抵扣', () => {
  const step = { action: { code: 'SAW' }, runs: 9 }
  const jobs = [
    { action: 'SAW', times: 7, done: 5 },
    { action: 'SAW', times: 3, done: 0 },
    { action: 'SAW', times: 0, foodOrder: {} },
    { action: 'OTHER', times: 0 },
  ]
  expect(plannedRuns(step, jobs)).toEqual({ endless: false, pending: 5, remaining: 4 })
  expect(plannedRuns(step, [...jobs, { action: 'SAW', times: 0, done: 1 }])).toMatchObject({ endless: true, remaining: 0 })
})
