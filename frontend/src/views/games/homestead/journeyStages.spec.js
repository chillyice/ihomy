import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { journeyStages } from './journeyStages'
import { locateSites, districts, height, width } from './yardMap'

const { buildings } = JSON.parse(
  readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url), 'utf8'),
)
it('每处场地只落一次，全部摆件挂到同一门手艺，各区使用独立地图坐标', () => {
  const sites = locateSites(buildings)
  expect(sites).toHaveLength(buildings.filter((row) => row.group !== 'DECOR').length)
  expect(sites.filter((site) => site.decor)).toHaveLength(buildings.filter((row) => row.group === 'DECOR').length)
  expect(sites.find((site) => site.code === 'ACADEMY')?.district).toBe(0)
  expect(
    sites
      .flatMap((site) => [site.code, site.decor?.code])
      .filter(Boolean)
      .sort(),
  ).toEqual(
    buildings
      .map((b) => b.code)

      .sort(),
  )
  for (const { x, y, district } of sites) {
    expect(districts[district]).toBeDefined()
    expect(x).toBeGreaterThanOrEqual(90)
    expect(width - x).toBeGreaterThanOrEqual(90)
    expect(y).toBeLessThan(height)
  }
  expect(districts.find((d) => d.key === 'forge').codes).toContain('WORKSHOP')
  for (const section of districts) {
    const rows = sites.filter((site) => districts[site.district] === section)
    const upper = rows.filter((site) => site.y < height / 2)
    expect(Math.abs(upper.length * 2 - rows.length)).toBeLessThanOrEqual(1)
  }
  expect(new Set(sites.map((site) => site.district)).size).toBe(districts.length)
})

const material = (item, qty) => ({ item, qty })
const action = (code, item, inputs = [], skill = 'COOKING') => ({ code, skill, level: 1, yields: [material(item, 1)], inputs })
function start() {
  return {
    content: {
      actions: [
        {
          ...action('G2_WOOD_T1_ALL', '', [], 'WOOD'),
          yields: [material('TIMBER', 1), material('PINE_TWIG', 1), material('MULBERRY_BRANCH', 1)],
        },
        { ...action('G2_FARM_T1_ALL', '', [], 'FARM'), yields: [material('BEAN', 1), material('PEA', 1)] },
        { ...action('wood', 'TIMBER', [], 'WOOD'), yields: [material('TIMBER', 4)] },
        { ...action('twig', 'PINE_TWIG', [], 'WOOD'), yields: [material('PINE_TWIG', 8)] },
        { ...action('beans', 'BEAN', [], 'FARM'), yields: [material('BEAN', 4)] },
        action('peas', 'PEA', [], 'FARM'),
        { ...action('P2_FOOD_T1_PREP', 'FLOUR', [material('BEAN', 2)]), yields: [material('FLOUR', 4)] },
        action('P2_FOOD_T1_FINISH_1', 'BREAD', [material('FLOUR', 2), material('PEA', 1)]),
      ],
      tools: [{ code: 'T_WOOD', steps: [{ coins: 60, materials: [material('TIMBER', 20), material('PINE_TWIG', 10)] }] }],
    },
    inventory: {},
    coins: 100,
    toolRows: [{ code: 'T_WOOD', tier: 0, craftSkill: 'CRAFT' }],
    buildingRows: [{ code: 'LUMBER_YARD', group: 'YARD', level: 0, materials: [material('PINE_TWIG', 40)] }],
    victories: 0,
    ferryStarted: false,
    trailDelivered: false,
    campaign: { bossKills: 0 },
  }
}
function next(state) {
  return journeyStages(state)
    .flatMap((stage) => stage.goals)
    .find((goal) => !goal.done && !goal.optional)
}
describe('从存档接续历程', () => {
  it('两样全缺按最低产量依次定向采集，够了直达木作，缺钱改去交易', () => {
    const state = start()
    expect(next(state).next).toMatchObject({ code: 'wood', runs: 5 })
    state.inventory.TIMBER = 20
    expect(next(state).next).toMatchObject({ code: 'twig', runs: 2 })
    state.inventory.PINE_TWIG = 10
    expect(next(state)).toMatchObject({ craft: 'CRAFT', tool: 'T_WOOD' })
    state.coins = 20
    expect(next(state).next).toMatchObject({ name: 'trade', pane: 'TRADE', gap: 40 })
  })
  it('开工后可直接首战，选做备饭从田作定向采集到灶台两道工序', () => {
    const state = start()
    state.toolRows[0].tier = 1
    expect(next(state)).toMatchObject({ name: 'equip', hand: true })
    state.toolRows[0].wornSlot = 'WEAPON'
    expect(next(state).next).toMatchObject({ name: 'timber', need: material('PINE_TWIG', 40) })
    state.buildingRows[0].phaseText = '在建'
    const meal = () => journeyStages(state)[1].goals[1]
    expect(next(state).name).toBe('fight')
    expect(meal().optional).toBe(true)
    expect(meal()).toMatchObject({ code: 'beans', runs: 1 })
    state.inventory.BEAN = 2
    expect(meal().code).toBe('peas')
    state.inventory.PEA = 1
    expect(meal().code).toBe('P2_FOOD_T1_PREP')
    state.inventory.FLOUR = 2
    expect(meal().code).toBe('P2_FOOD_T1_FINISH_1')
    state.inventory.BREAD = 1
    expect(next(state).name).toBe('fight')
  })
  it('身无分文时只推荐够用的桑枝，赶集溢价按额度拆算', () => {
    const s = start()
    s.coins = 0
    s.content.items = [{ code: 'MULBERRY_BRANCH', sellPrice: 3 }]
    s.inventory = { TIMBER: 20, PINE_TWIG: 10, MULBERRY_BRANCH: 30 }
    s.bagGroups = [{ rows: [{ code: 'MULBERRY_BRANCH', qty: 30, basePrice: 3, price: 3, sellBonusBp: 0 }] }]
    expect(next(s).next.sale.qty).toBe(20)
    s.marketOrders = [{ code: 'MULBERRY_BRANCH', price: 6, remaining: 5 }]
    expect(next(s).next.sale.qty).toBe(15)
  })
  it('带回首胜秘籍后先上阵，首章图样接到采撷、制腕箍、穿戴与免费单挑，能打赢再筹门票', () => {
    const s = start()
    s.toolRows[0].tier = 1
    s.buildingRows[0].level = 1
    Object.assign(s, { victories: 1, ferryStarted: true, trailDelivered: true, trailWood: true, power: 0, coins: 0 })
    s.combatSkills = { schools: [{ skills: [{ code: 'COMMON_STRIKE', bookQty: 1 }] }], order: [] }
    s.content.equipment = [
      { code: 'TRAIL_WOOD_A', slot: 'WRIST', craftSkill: 'CRAFT', craft: { coins: 15, materials: [material('FLAX', 2)] } },
    ]
    s.content.actions.push({ ...action('flax', 'FLAX', [], 'FORAGE'), yields: [material('FLAX', 2)] })
    s.content.monsters = [
      { code: 'rabbit', battle: { power: 4 } },
      { code: 'wolf', battle: { power: 175 } },
    ]
    s.content.dungeons = [{ boss: 'boss1', monsters: ['rabbit', 'wolf'], tier: 1 }]
    s.content.items = [{ code: 'MULBERRY_BRANCH', sellPrice: 3 }]
    s.inventory.MULBERRY_BRANCH = 15
    s.bagGroups = [{ rows: [{ code: 'MULBERRY_BRANCH', qty: 15, basePrice: 3, price: 3, sellBonusBp: 0 }] }]
    expect(next(s).name).toBe('learn')
    s.combatSkills.order.push('COMMON_STRIKE')
    expect(next(s).next).toMatchObject({ name: 'cuffSupply', code: 'flax', runs: 1 })
    s.inventory.FLAX = 2
    expect(next(s).next.sale.qty).toBe(5)
    s.coins = 15
    expect(next(s).next.tool).toBe('TRAIL_WOOD_A')
    s.gearInstRows = [{ code: 'TRAIL_WOOD_A' }]
    expect(next(s).next.slot).toBe('WRIST')
    s.coins = 0
    s.power = 5
    expect(next(s).next).toMatchObject({ name: 'practice', target: 'wolf' })
    s.campaign.reports = [{ won: true, target: 'wolf' }]
    expect(next(s).next).toMatchObject({ name: 'ticket', sale: { qty: 5 } })
    s.coins = 15
    expect(next(s)).toMatchObject({ target: 'boss1', fee: 15 })
    expect(next(s).next).toBeFalsy()
  })
  it('首胜后不因食物耗尽回退，保留玩家跳过的阶段，摆件满级不算场地满级', () => {
    const state = start()
    state.victories = 1
    state.riverRevision = 99
    state.trailRevision = 99
    state.toolRows[0].tier = 3
    state.buildingRows[0].level = 2
    state.buildingRows.push({ group: 'DECOR', maxed: true })
    expect(next(state).name).toBe('river')
    state.ferryStarted = true
    expect(next(state).name).toBe('trail')
    state.trailDelivered = true
    expect(next(state).name).toBe('boss')
    state.campaign.bossKills = 1
    expect(next(state).name).toBe('master')
    state.buildingRows[0].maxed = true
    expect(next(state).name).toBe('artisan')
    state.toolRows[0].maxed = true
    expect(journeyStages(state).every((s) => s.done)).toBe(true)
  })
})
