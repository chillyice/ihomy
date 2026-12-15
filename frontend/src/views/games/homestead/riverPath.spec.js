import { describe, expect, it } from 'vitest'
import { buildRiverPath } from './riverPath'
import messages from './riverPathMessages'

function riverAt(levels = [0, 0]) {
  const places = ['WOOD', 'STONE'].map((skill, i) => ({
    skill,
    level: levels[i],
    stages: [1, 2, 3, 4].map((level) => ({ level, cost: { [skill]: level * 10 } })),
  }))
  const routes = ['REEDS', 'KILN', 'STARS'].map((code, i) => ({ code, required: [0, 4, 6][i], finished: 0, cost: { [code]: 4 } }))
  return {
    quay: { places, total: levels[0] + levels[1], fair: { claimed: false } },
    voyage: { routes, pages: routes.map((route) => ({ route: route.code, unlocked: false })), remaining: 3 },
    tickets: 0,
    pages: 0,
    water: { best: -1, clears: 0, lights: [1, 2, 3] },
    collected: [],
    stamps: [
      { skill: 'WOOD', price: 6, pages: 0 },
      { skill: 'STONE', price: 12, pages: 1 },
    ],
    wharves: places.map(({ skill, level }) => ({
      skill,
      limit: level >= 3 ? 8 : 0,
      sent: 0,
      cargo: [
        { item: skill + '_OIL', size: 12, price: 1 },
        { item: skill + '_KIT', size: 12, price: 3, wanted: true },
      ],
    })),
  }
}
function pastIntro(levels) {
  const state = riverAt(levels)
  state.voyage.routes[0].finished = 1
  state.water.clears = 1
  state.collected.push('WOOD')
  return state
}

describe('百工渡游玩指引', () => {
  it('优先给出船坞和具体缺料，其他铺面备齐时也可先结识那里的同行者', () => {
    const state = riverAt()
    const snapshot = structuredClone(state)
    expect(buildRiverPath(state, { WOOD: 4 })).toMatchObject({
      done: 0,
      action: 'repair',
      site: { skill: 'WOOD' },
      missing: { item: 'WOOD', count: 6 },
    })
    expect(buildRiverPath(state, { STONE: 10 }).site.skill).toBe('STONE')
    expect(state).toEqual(snapshot)
  })

  it('首航能查缺少的出航物资，航次用完时仍可接着走在途航程', () => {
    const state = riverAt([1, 0])
    expect(buildRiverPath(state)).toMatchObject({ action: 'depart', route: { code: 'REEDS' }, missing: { item: 'REEDS', count: 4 } })
    state.voyage.remaining = 0
    expect(buildRiverPath(state).tab).toBe('water')
    state.voyage.trip = { step: 2, route: 'REEDS' }
    expect(buildRiverPath(state)).toMatchObject({ action: 'resume', tab: 'voyage', trip: { step: 2 } })
  })

  it('按首枚印记价格给出够用的灯数，重走只算比今日最佳多出的花灯', () => {
    const state = riverAt([1, 0])
    state.voyage.routes[0].finished = 1
    expect(buildRiverPath(state)).toMatchObject({ action: 'light', lights: 2, stamp: { price: 6 } })
    state.tickets = 3
    expect(buildRiverPath(state).lights).toBe(1)
    state.water.best = 1
    expect(buildRiverPath(state).lights).toBe(3)
  })

  it('首枚印记先满足铺面、手记和潮签，再指向对应印记', () => {
    const state = pastIntro([0, 1])
    state.collected = []
    state.tickets = 12
    expect(buildRiverPath(state)).toMatchObject({ action: 'repair', site: { skill: 'WOOD' } })
    state.pages = 1
    expect(buildRiverPath(state)).toMatchObject({ action: 'unlock', stamp: { skill: 'STONE' } })
    state.tickets = 4
    expect(buildRiverPath(state).action).toBe('light')
  })

  it('今天灯已全亮时优先用有余舱的铺子和库存中的急需品补潮签', () => {
    const state = pastIntro([3, 3])
    state.collected = []
    state.water.best = 3
    state.wharves[0].sent = 8
    expect(buildRiverPath(state, { STONE_OIL: 24, STONE_KIT: 12 })).toMatchObject({
      action: 'ship',
      site: { skill: 'STONE' },
      cargo: { item: 'STONE_KIT' },
    })
    state.wharves[1].sent = 8
    expect(buildRiverPath(state).action).toBe('depart')
  })

  it('开货船优先修到第三期，通新航线允许跨铺累计，用服务端门槛', () => {
    const state = pastIntro([1, 2])
    expect(buildRiverPath(state, { WOOD: 20 })).toMatchObject({ goal: { id: 'port' }, site: { skill: 'STONE' } })
    const open = pastIntro([3, 0])
    expect(buildRiverPath(open)).toMatchObject({ action: 'repair', site: { skill: 'STONE' }, route: { code: 'KILN' } })
    const ready = pastIntro([3, 1])
    expect(buildRiverPath(ready)).toMatchObject({ action: 'depart', route: { code: 'KILN' } })
    ready.voyage.routes[1].finished = 1
    expect(buildRiverPath(ready)).toMatchObject({ action: 'repair', route: { code: 'STARS', required: 6 } })
  })

  it('开市只领一次，补手记优先选可负担且有未记录结局的航线，耗尽机会后给出休息提示', () => {
    const state = pastIntro([4, 4])
    for (const route of state.voyage.routes) route.finished = 1
    expect(buildRiverPath(state).action).toBe('fair')
    state.quay.fair.claimed = true
    state.voyage.pages[0].unlocked = true
    expect(buildRiverPath(state, { REEDS: 10, STARS: 4 })).toMatchObject({ goal: { id: 'journal' }, route: { code: 'STARS' } })
    state.voyage.remaining = 0
    expect(buildRiverPath(state).action).toBe('rest')
  })

  it('老档跨日后保留全部里程，继续提供日常选择', () => {
    const state = pastIntro([4, 4])
    state.quay.fair.claimed = true
    for (const route of state.voyage.routes) route.finished = 1
    for (const page of state.voyage.pages) page.unlocked = true
    state.collected.push('STONE')
    const plan = buildRiverPath(state)
    expect(plan.done).toBe(plan.goals.length)
    expect(plan.tab).toBe('water')
    state.water.best = 3
    expect(buildRiverPath(state).tab).toBe('cargo')
    for (const wharf of state.wharves) wharf.sent = wharf.limit
    expect(buildRiverPath(state).tab).toBe('stamps')
  })

  it('中英指引键和插值一致', () => {
    const params = (value) =>
      typeof value === 'string'
        ? (value.match(/\{\w+\}/g) || []).sort()
        : Object.fromEntries(Object.entries(value).map(([key, child]) => [key, params(child)]))
    expect(params(messages.en)).toEqual(params(messages['zh-CN']))
  })
})
