import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { journeyStages } from './journeyStages'
import { locateSites, districts, height, span } from './yardMap'

const { buildings } = JSON.parse(
  readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url), 'utf8'),
)
it('每处场地只落一次，全部摆件挂到同一门手艺，寻址点留在长卷内', () => {
  const sites = locateSites(buildings)
  expect(sites).toHaveLength(30)
  expect(sites.filter((site) => site.decor)).toHaveLength(19)
  expect(
    sites
      .flatMap((site) => [site.code, site.decor?.code])
      .filter(Boolean)
      .sort(),
  ).toEqual(buildings.map((b) => b.code).sort())
  for (const { x, y, district } of sites) {
    expect(Math.floor(x / span)).toBe(district)
    expect(y).toBeLessThan(height)
  }
  expect(new Set(sites.map((site) => site.district)).size).toBe(districts.length)
})

const material = (item, qty) => ({ item, qty })
const action = (code, item, inputs = [], skill = 'COOKING') => ({ code, skill, level: 1, yields: [{ item }], inputs })
function start() {
  return {
    content: {
      actions: [
        action('G2_WOOD_T1_ALL', 'BOTH', [], 'WOOD'),
        action('twig', 'PINE_TWIG', [], 'WOOD'),
        action('beans', 'BEAN', [], 'FARM'),
        action('peas', 'PEA', [], 'FARM'),
        action('P2_FOOD_T1_PREP', 'FLOUR', [material('BEAN', 2)]),
        action('P2_FOOD_T1_FINISH_1', 'BREAD', [material('FLOUR', 2), material('PEA', 1)]),
      ],
      tools: [{ code: 'T_WOOD', steps: [{ coins: 60, materials: [material('TIMBER', 20), material('PINE_TWIG', 10)] }] }],
    },
    inventory: {},
    coins: 100,
    toolRows: [{ code: 'T_WOOD', tier: 0, craftSkill: 'CRAFT' }],
    buildingRows: [{ code: 'LUMBER_YARD', group: 'YARD', level: 0, materials: [material('PINE_TWIG', 40)] }],
    victories: 0,
    riverRevision: 0,
    trailRevision: 0,
    campaign: { bossKills: 0 },
  }
}
function next(state) {
  return journeyStages(state)
    .flatMap((stage) => stage.goals)
    .find((goal) => !goal.done)
}
describe('从存档接续历程', () => {
  it('两样全缺先去同采，够了直达木作，缺钱改去交易', () => {
    const state = start()
    expect(next(state).code).toBe('G2_WOOD_T1_ALL')
    state.inventory.TIMBER = 20
    expect(next(state).code).toBe('twig')
    state.inventory.PINE_TWIG = 10
    expect(next(state)).toMatchObject({ craft: 'CRAFT', tool: 'T_WOOD' })
    state.coins = 20
    expect(next(state).next).toEqual({ name: 'trade', pane: 'TRADE', done: false })
  })
  it('开工后进入备饭，豆粉、豌豆和成品分别导向正确的工序', () => {
    const state = start()
    state.toolRows[0].tier = 1
    expect(next(state)).toMatchObject({ name: 'yard', need: material('PINE_TWIG', 40) })
    state.buildingRows[0].phaseText = '在建'
    expect(next(state).code).toBe('beans')
    state.inventory.BEAN = 2
    expect(next(state).code).toBe('P2_FOOD_T1_PREP')
    state.inventory.FLOUR = 2
    expect(next(state).code).toBe('peas')
    state.inventory.PEA = 1
    expect(next(state).code).toBe('P2_FOOD_T1_FINISH_1')
    state.inventory.BREAD = 1
    expect(next(state).name).toBe('fight')
  })
  it('首胜后不因食物耗尽回退，保留玩家跳过的阶段，摆件满级不算场地满级', () => {
    const state = start()
    state.victories = 1
    state.toolRows[0].tier = 3
    state.buildingRows[0].level = 2
    state.buildingRows.push({ group: 'DECOR', maxed: true })
    expect(next(state).name).toBe('river')
    state.riverRevision = 1
    expect(next(state).name).toBe('trail')
    state.trailRevision = 1
    expect(next(state).name).toBe('boss')
    state.campaign.bossKills = 1
    expect(next(state).name).toBe('master')
    state.buildingRows[0].maxed = true
    expect(next(state).name).toBe('artisan')
    state.toolRows[0].maxed = true
    expect(journeyStages(state).every((s) => s.done)).toBe(true)
  })
})
