import { describe, expect, it } from 'vitest'
import { center, comboMultiplier, createGame, LEVEL_COUNT, MAX_ANGLE, R, shoot, SX, SY, traceShot, W, WARN_Y } from './bubbleEngine'
import { seededRng } from './seededRng'

const rowGame = (row, fields = {}) => ({ ...createGame(), grid: [row], ...fields })
const pair = [0, 0, 0, 0, 1, 1, 0, 0, 0, 0]

describe('潮汐岛 · 命中奖励', () => {
  it('三连、六连额外加分，五连以后倍率封顶，奖励不再乘倍率', () => {
    expect([0, 1, 2, 3, 4, 5, 6].map(comboMultiplier)).toEqual([1, 1, 1.25, 1.5, 1.75, 2, 2])
    for (const [combo, points, tideBonus] of [
      [2, 200, 50],
      [3, 175, 0],
      [4, 200, 0],
      [5, 250, 50],
    ]) {
      const state = { ...createGame(), combo, tidePoints: 50, score: 500 }
      expect(shoot(state, { angle: 0 })).toMatchObject({
        tideBonus,
        points,
        state: { bestCombo: combo + 1, bestClear: 10, score: 500 + points, tidePoints: 50 + tideBonus },
      })
    }
  })

  it('首关爆破与通关都能触发三连奖励，一局内只计两笔', () => {
    let s = createGame({ level: 1, seed: 701 })
    for (const angle of [0, -0.105, -0.77, 0, -0.175, 0.175]) {
      const hit = shoot(s, { angle, bomb: s.shots === 2 })
      expect(hit.tideBonus).toBe(hit.state.shots % 3 ? 0 : 50)
      expect(hit.state.score).toBe(s.score + hit.points)
      s = hit.state
    }
    expect(s).toMatchObject({ status: 'won', score: 868, bestCombo: 6, tidePoints: 100 })
  })

  it('失手打断连击但保留高光数据，不发放奖励', () => {
    const s = { ...createGame(), combo: 2, bestCombo: 5, bestClear: 13, tidePoints: 50 }
    expect(shoot(s, { angle: 0, swap: true })).toMatchObject({
      points: 0,
      tideBonus: 0,
      state: { combo: 0, bestCombo: 5, bestClear: 13, tidePoints: 50 },
    })
  })
})

describe('潮汐岛 · 瞄准与落位', () => {
  it('首关正中发射消除整簇，返回的动画起点、落点和计分与预览一致', () => {
    const s = createGame()
    const before = JSON.stringify(s)
    const preview = traceShot(s, 0)
    const hit = shoot(s, { angle: 0 })
    expect(hit.path).toEqual(preview.path)
    expect(hit.cell).toEqual(preview.cell)
    expect(hit.path[0]).toEqual({ x: SX, y: SY })
    expect(hit.path.at(-1)).toEqual(center(s, hit.cell.r, hit.cell.c))
    expect(hit.popped).toHaveLength(10)
    expect(hit.state).toMatchObject({ shots: 1, score: 100, combo: 1, charge: 50, current: 2 })
    expect(JSON.stringify(s)).toBe(before)
  })

  it('空顶行区域可以直接吸顶，恰好撞角与多次反弹也不会越界或覆盖原球', () => {
    const s = rowGame([1, 0, 0, 0, 0, 0, 0, 0, 0, 0])
    const height = SY - center(s, 0, 0).y
    const corner = traceShot(s, Math.atan((W - R - SX) / height))
    expect(corner.cell).toEqual({ r: 0, c: 9 })
    for (const sign of [-1, 1]) {
      const { cell, path } = traceShot(s, sign * MAX_ANGLE)
      expect(path.length).toBeGreaterThan(5)
      for (const point of path.slice(1, -2)) {
        expect(Math.min(Math.abs(point.x - R), Math.abs(point.x - W + R))).toBeLessThan(1e-7)
      }
      expect(s.grid[cell.r]?.[cell.c]).toBeFalsy()
      expect(cell.c).toBeLessThan(10 - (cell.r % 2))
    }
  })

  it('拒绝无效方向、提前使用炸弹和结束后的操作', () => {
    const s = createGame()
    for (const angle of [Infinity, NaN, undefined, -MAX_ANGLE - 0.01, MAX_ANGLE + 0.01]) {
      expect(shoot(s, { angle })).toBeNull()
    }
    expect(shoot(s, { angle: 0, bomb: true })).toBeNull()
    expect(shoot({ ...s, status: 'lost' }, { angle: 0 })).toBeNull()
  })
})

describe('潮汐岛 · 消除、特殊球与潮汐', () => {
  it('未消重置连击，换球后原来的主球会留在炮口', () => {
    const s = { ...createGame(), combo: 3 }
    const result = shoot(s, { angle: 0, swap: true })
    expect(result).toMatchObject({ color: 2, swap: true, bomb: false, state: { current: 1, combo: 0 } })
    expect(result.state.grid[result.cell.r][result.cell.c]).toBe(2)
  })

  it('落位先破冰再匹配，打光的颜色会从弹仓移除', () => {
    const s = rowGame([2, 0, 0, 0, 11, 1, 0, 0, 0, 0])
    const result = shoot(s, { angle: 0 })
    expect(result.cracked).toEqual([{ ...center(s, 0, 4), value: 11 }])
    expect(result.popped.map((p) => p.value)).toEqual([1, 1, 1])
    expect(result.state).toMatchObject({ current: 2, next: 2 })
  })

  it('左右切断挂绳可连续救星，目标达成即过关，悬空球加分并提供能量', () => {
    const s = createGame({ level: 2 })
    const left = shoot(s, { angle: -0.22 })
    expect(left.dropped).toEqual([{ ...center(s, 4, 1), value: 7 }])
    expect(left.state).toMatchObject({ saved: 1, score: 120, charge: 33, status: 'playing' })
    const right = shoot(left.state, { angle: 0.22 })
    expect(right.state).toMatchObject({ saved: 2, combo: 2, status: 'won' })
    expect(right.points).toBeGreaterThan(left.points)
    expect(right.state.grid.length).toBeGreaterThan(0)
  })

  it('蓄满后炸掉两圈内的礁石、海星、冰球，保留普通弹及换球选择', () => {
    const s = rowGame([1, 1, 1, 8, 7, 13, 3, 3, 3, 3], { charge: 100, next: 3 })
    const result = shoot(s, { angle: 0, bomb: true, swap: true })
    expect(result.popped.map((p) => p.value).sort((a, b) => a - b)).toEqual([3, 7, 8, 13])
    expect(result.state).toMatchObject({ charge: 0, current: 3, next: 1, saved: 1 })
  })

  it('最后一发先结算胜利，首行仅剩悬挂物时整串掉落，结算保留合法弹色', () => {
    const s = rowGame([8, 7, 0, 0, 1, 1, 0, 0, 0, 0], { limit: 1, charge: 100 })
    for (const bomb of [true, false]) {
      const result = shoot(s, { angle: 0, bomb })
      expect(result.state).toMatchObject({ status: 'won', grid: [], current: 1, next: 2 })
      expect(result.dropped).toHaveLength(2)
    }
    expect(shoot(s, { angle: 0, swap: true }).state.status).toBe('lost')
  })

  it('失误累计下压时所有原有球保持横坐标，多次交替错行仍合法', () => {
    let s = createGame({ level: 3 })
    for (let i = 0; i < 3; i++) {
      const { state, pushed } = shoot({ ...s, current: 6, untilPush: 1 }, { angle: [0, 0.7, -0.7][i] })
      expect(pushed).toBe(true)
      expect(state.untilPush).toBe(6)
      s.grid.forEach((row, r) =>
        row.forEach((v, c) => {
          if (!v) return
          expect(state.grid[r + 1][c]).toBe(v)
          expect(center(state, r + 1, c).x).toBe(center(s, r, c).x)
        }),
      )
      s = state
    }
  })

  it('触线前能靠匹配脱险，落下未消才判负', () => {
    const grid = Array.from({ length: 12 }, (_, r) => Array(10 - (r % 2)).fill(1))
    const s = { ...createGame(), grid }
    expect(center(s, 11, 0).y + R).toBeLessThan(WARN_Y)
    expect(shoot(s, { angle: 0 }).state.status).toBe('won')
    expect(shoot(s, { angle: 0, swap: true }).state.status).toBe('lost')
  })
})

describe('潮汐岛 · 关卡与多人回放', () => {
  it('12 关目标和形状各异，每关首发都有可消的落点', () => {
    const goals = [0, 2, 0, 3, 0, 3, 0, 3, 0, 4, 0, 5]
    const boards = new Set()
    goals.forEach((goal, i) => {
      const s = createGame({ level: i + 1 })
      boards.add(JSON.stringify(s.grid))
      expect(s.goal).toBe(goal)
      s.grid.forEach((row, r) => expect(row).toHaveLength(10 - (r % 2)))
      const openings = Array.from({ length: 31 }, (_, i) => (i - 15) * 0.08)
      expect(openings.some((angle) => shoot(s, { angle }).popped.length >= 3)).toBe(true)
    })
    expect(boards.size).toBe(LEVEL_COUNT)
  })

  it('同种子 PK 只需操作序列就能重放相同局面和分数，最多 30 发', () => {
    const start = createGame({ mode: 'duel', seed: 56 })
    expect(start.limit).toBe(30)
    const random = seededRng(560)
    const actions = []
    let s = start
    while (s.status === 'playing') {
      const action = { angle: (random() * 2 - 1) * MAX_ANGLE, swap: random() > 0.5, bomb: s.charge === 100 }
      actions.push(action)
      s = shoot(s, action).state
      expect(s.shots).toBeLessThanOrEqual(30)
    }
    const replay = JSON.parse(JSON.stringify(actions)).reduce((board, action) => shoot(board, action).state, start)
    expect(replay).toEqual(s)
    const atLimit = shoot(rowGame(pair, { mode: 'duel', limit: 30, shots: 29 }), { angle: 0 })
    expect(atLimit.state).toMatchObject({ status: 'won', wave: 1, shots: 30 })
  })

  it('无尽和 PK 清空后补新一波，后期礁石与冰球不会混进弹仓', () => {
    for (const mode of ['endless', 'duel']) {
      for (let wave = 1; wave <= 15; wave++) {
        const s = { ...createGame({ mode, seed: wave }), grid: [pair], current: 1, wave }
        const { state } = shoot(s, { angle: 0 })
        expect(state).toMatchObject({ status: 'playing', wave: wave + 1, shots: 1 })
        for (const v of [state.current, state.next]) {
          expect([1, 2, 3, 4, 5, 6]).toContain(v)
          expect(state.grid.at(-1)).toContain(v)
        }
      }
    }
  })
})
