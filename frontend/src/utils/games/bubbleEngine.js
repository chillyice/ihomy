// 泡泡龙。盘面与每发操作都可直接序列化，瞄准、实射、房间重放共用同一条射线。
import { seededRng } from './seededRng.js'

export const W = 400
export const H = 560
export const R = 20
export const SX = W / 2
export const SY = 503
export const WARN_Y = 427
export const MAX_ANGLE = (73 * Math.PI) / 180
const TOP = R + 4
const ROW_H = R * Math.sqrt(3)
const COLS = W / (2 * R)
const STAR = 7
const ROCK = 8
const ICE = 10

// 1..6 普通球、A..F 对应色冰球、* 海星、# 礁石。海星放在悬垂的分支上，
// 利用反弹剪断上方色带，或把蓄力留到最后，跳过外围直接炸掉星群。
const LEVELS = [
  { limit: 14, push: 0, ammo: [1, 2], rows: ['3344224433', '344222443', '.22111122.', '.2211122.', '.33.11.33.'] },
  { limit: 9, push: 0, ammo: [4, 2], rows: ['3322114433', '322111443', '.44....22.', '.44...22.', '.*......*.'] },
  { limit: 15, push: 6, ammo: [1, 2], rows: ['1122334411', '122334411', '.23344112.', '.3344112.', '.44112233.', '4411.2233'] },
  { limit: 13, push: 6, ammo: [2, 3], rows: ['.33122133.', '331222133', '.11*44*11.', '..22.33..', '..2.44.3..', '...1*1...'] },
  { limit: 19, push: 5, ammo: [2, 5], rows: ['1122334455', '122334455', '.33#44#11.', '.33.4.11.', '...5522...', '..55222..'] },
  {
    limit: 18,
    push: 5,
    ammo: [1, 2],
    rows: ['2244115533', '244111553', '.5*3##3*2.', '.552*322.', '..2.11.4..', '.22.1.44.', '.44....55.'],
  },
  { limit: 20, push: 5, ammo: [5, 3], rows: ['3344552211', '3DD5522AA', '.11E33C44.', '.11.3.44.', '22A.55.D33', '22..5..33'] },
  {
    limit: 18,
    push: 4,
    ammo: [3, 4],
    rows: ['1155443322', '1B5D*3CA2', '.2*4E55*1.', '.24ECE51.', '.3#1111#4.', '.33.1.44.', '..554422..'],
  },
  {
    limit: 25,
    push: 4,
    ammo: [3, 1],
    rows: ['3322445511', '3B2#4#5A1', '11A.33.D44', '1D.CCC.B4', '.44E22E22.', '.445E522.', '...3113...', '..33.33..'],
  },
  {
    limit: 21,
    push: 4,
    ammo: [1, 2],
    rows: ['2233554411', '2C#*E*#A1', '.11422433.', '.*B424B*.', '.22#33#55.', '.2.3C3.5.', '.3.1AA1.4.', '.33...44.'],
  },
  {
    limit: 28,
    push: 4,
    ammo: [6, 3],
    rows: ['4422665533', '4A2FF5A33', '11#1331#22', '1B1C3C1B2', '.221##155.', '22A444A55', '.166DD661.', '.1F333F1.', '..66..66..'],
  },
  {
    limit: 24,
    push: 3,
    ammo: [3, 4],
    rows: ['6611332255', '6*1#4#2*5', '.2B4**4C3.', '22D5F5D33', '.4#55*5#1.', '44.2B2.11', '.4C2B2C11.', '333.2.333', '.11....55.'],
  },
]
export const LEVEL_COUNT = LEVELS.length

// 下压时翻转首行的偏移量，已有球只向下移动，横向位置和邻接关系不变。
const shift = (state, r) => (state.offset + r) % 2
const width = (state, r) => COLS - shift(state, r)

export function center(state, r, c) {
  return { x: (2 * c + 1 + shift(state, r)) * R, y: TOP + r * ROW_H }
}

function neighbors(state, r, c) {
  const right = c + shift(state, r)
  return [
    [r, c - 1],
    [r, c + 1],
    [r - 1, right - 1],
    [r - 1, right],
    [r + 1, right - 1],
    [r + 1, right],
  ].filter(([i, j]) => i >= 0 && j >= 0 && j < width(state, i))
}

function pickColor(palette, random, avoid) {
  const choices = palette.filter((v) => v !== avoid)
  return choices[Math.floor(random() * choices.length)] ?? palette[0]
}

const wavePressure = (wave) => Math.max(3, 6 - wave)

function colorRow(size, palette, random) {
  const row = []
  while (row.length < size) {
    const color = pickColor(palette, random, row.at(-1))
    row.push(color, color)
    if (random() < 0.3) row.push(color)
  }
  return row.slice(0, size)
}

function startWave(state) {
  const random = seededRng(state.seed + state.wave * 1031)
  const palette = [1, 2, 3, 4, 5, 6].slice(0, 3 + state.wave)
  state.offset = 0
  state.untilPush = wavePressure(state.wave)
  const rows = Math.min(8, 4 + state.wave)
  state.grid = Array.from({ length: rows }, (_, r) => {
    const row = colorRow(width(state, r), palette, random)
    if (state.wave > 1 && r > 0 && r <= state.wave && r < rows - 1) {
      const c = Math.floor(random() * row.length)
      row[c] = r % 2 ? row[c] + ICE : ROCK
    }
    return row
  })
  const bottom = state.grid.at(-1)
  state.current = bottom[0]
  state.next = bottom.find((v) => v !== state.current)
}

export function createGame({ mode = 'story', level = 1, seed = 0 } = {}) {
  const stage = LEVELS[level - 1]
  const state = {
    mode,
    level,
    seed,
    wave: 1,
    offset: 0,
    shots: 0,
    score: 0,
    charge: 0,
    combo: 0,
    bestCombo: 0,
    bestClear: 0,
    tidePoints: 0,
    saved: 0,
    goal: 0,
    limit: mode === 'duel' ? 30 : 0,
    status: 'playing',
  }
  if (mode === 'story') {
    state.grid = stage.rows.map((row) =>
      Array.from(row, (v) => {
        if (v === '*') return STAR
        if (v === '#') return ROCK
        if (v === '.') return 0
        return Number(v) || ICE + v.charCodeAt(0) - 64
      }),
    )
    state.goal = state.grid.flat().filter((v) => v === STAR).length
    state.limit = stage.limit
    state.untilPush = stage.push
    state.current = stage.ammo[0]
    state.next = stage.ammo[1]
  } else {
    startWave(state)
  }
  return state
}

// 碰到球只能吸到该球相邻的空位，撞顶只能贴在顶行。
function snap(state, x, y, hit) {
  const cells = hit ? neighbors(state, hit.r, hit.c) : state.grid[0].map((_, c) => [0, c])
  let best = Infinity
  let cell = null
  for (const [r, c] of cells) {
    if (state.grid[r]?.[c]) continue
    const p = center(state, r, c)
    const distance = (x - p.x) ** 2 + (y - p.y) ** 2
    if (distance + 1e-7 < best) {
      best = distance
      cell = { r, c }
    }
  }
  return cell
}

/** 从正上方顺时针计弧度。分段求射线与扩张圆的最早交点，弹速与设备帧率均不参与判定。 */
export function traceShot(state, angle) {
  if (state.status !== 'playing' || !Number.isFinite(angle) || Math.abs(angle) > MAX_ANGLE) return null
  let x = SX
  let y = SY
  // 不同浏览器的三角函数尾位可能不同，量化后再求交，避免重放时擦边球分叉。
  let dx = Math.round(Math.sin(angle) * 1e9) / 1e9
  const dy = -Math.round(Math.cos(angle) * 1e9) / 1e9
  const path = [{ x, y }]
  while (true) {
    const wall = dx ? ((dx > 0 ? W - R : R) - x) / dx : Infinity
    const top = (TOP - y) / dy
    let distance = Math.min(wall, top)
    let hit = null
    for (let r = 0; r < state.grid.length; r++) {
      const row = state.grid[r]
      for (let c = 0; c < row.length; c++) {
        if (!row[c]) continue
        const p = center(state, r, c)
        const u = p.x - x
        const v = p.y - y
        const projection = u * dx + v * dy
        if (projection <= 0) continue
        // 略放宽擦边球，让玩家能瞄进相切的两列之间。
        const chord = (R * 1.94) ** 2 - (u * dy - v * dx) ** 2
        if (chord <= 0) continue
        const t = projection - Math.sqrt(chord)
        if (t >= 0 && t <= distance) {
          hit = { r, c }
          distance = t
        }
      }
    }
    x += dx * distance
    y += dy * distance
    path.push({ x, y })
    if (hit || top <= wall) {
      const cell = snap(state, x, y, hit)
      if (!cell) return null
      path.push(center(state, cell.r, cell.c))
      return { path, cell }
    }
    dx = -dx
  }
}

// 六邻域搜索。传入 color 找同色连通块，否则找仍挂在顶行的泡泡。
function connected(state, stack, color = 0) {
  const seen = new Set()
  while (stack.length) {
    const [r, c] = stack.pop()
    const value = state.grid[r]?.[c]
    const index = r * COLS + c
    if (!value || seen.has(index) || (color && value !== color)) continue
    seen.add(index)
    stack.push(...neighbors(state, r, c))
  }
  return seen
}

function resolve(state, cell, color, bomb) {
  const { grid } = state
  const popped = []
  const dropped = []
  const cracked = []
  const remove = (r, c, list) => {
    const value = grid[r]?.[c]
    if (!value) return
    list.push({ ...center(state, r, c), value })
    grid[r][c] = 0
  }
  const { r, c } = cell
  const around = neighbors(state, r, c)
  if (bomb) {
    for (const [i, j] of around) {
      remove(i, j, popped)
      for (const [a, b] of neighbors(state, i, j)) remove(a, b, popped)
    }
  } else {
    if (!grid[r]) grid.push(Array(width(state, r)).fill(0))
    grid[r][c] = color
    for (const [i, j] of around) {
      const value = grid[i]?.[j]
      if (value > ICE) {
        cracked.push({ ...center(state, i, j), value })
        grid[i][j] -= ICE
      }
    }
    const group = connected(state, [[r, c]], color)
    if (group.size >= 3) {
      for (const index of group) remove(Math.floor(index / COLS), index % COLS, popped)
    }
  }
  if (popped.length) {
    // 礁石和海星只能挂在泡泡上，不单独充当天花板的锚。
    const anchors = grid[0].flatMap((v, j) => (v && v !== STAR && v !== ROCK ? [[0, j]] : []))
    const held = connected(state, anchors)
    grid.forEach((row, i) =>
      row.forEach((value, j) => {
        if (value && !held.has(i * COLS + j)) remove(i, j, dropped)
      }),
    )
    while (grid.length && !grid.at(-1).some(Boolean)) grid.pop()
  }
  return { popped, dropped, cracked }
}

export function comboMultiplier(combo) {
  return 1 + Math.min(4, Math.max(0, combo - 1)) * 0.25
}

/** 单发结算。事件坐标均在下压或换波之前，调用方可用旧盘面完整播放动画。 */
export function shoot(state, action) {
  const { angle, swap = false, bomb = false } = action ?? {}
  if (typeof swap !== 'boolean' || typeof bomb !== 'boolean' || (bomb && state.charge !== 100)) return null
  const trace = traceShot(state, angle)
  if (!trace) return null
  const next = { ...state, shots: state.shots + 1, grid: state.grid.map((row) => row.slice()) }
  if (swap) [next.current, next.next] = [next.next, next.current]
  const color = next.current
  const effects = resolve(next, trace.cell, color, bomb)
  const { popped, dropped, cracked } = effects
  const stars = [...popped, ...dropped].filter((p) => p.value === STAR).length
  next.saved += stars
  next.combo = popped.length ? state.combo + 1 : 0
  next.bestCombo = Math.max(state.bestCombo, next.combo)
  next.bestClear = Math.max(state.bestClear, popped.length + dropped.length)
  // 每三连固定送分，独立于连击倍率和过关奖励。房间只传操作，重放时由同一规则结算。
  const tideBonus = next.combo && next.combo % 3 === 0 ? 50 : 0
  next.tidePoints += tideBonus
  const base = popped.length * 10 + dropped.length * 20 + stars * 50 + cracked.length * 5
  let points = Math.round(base * comboMultiplier(next.combo)) + tideBonus
  next.charge = bomb ? 0 : Math.min(100, state.charge + popped.length * 5 + dropped.length * 8 + (next.combo > 1 ? 5 : 0))

  const story = state.mode === 'story'
  const clear = next.goal ? next.saved >= next.goal : !next.grid.length
  const last = next.shots === next.limit
  let pushed = false
  if (clear) {
    points += story ? (next.limit - next.shots) * 10 : 200
    if (story || last) next.status = 'won'
    else {
      next.wave++
      startWave(next)
    }
  } else {
    // 种子和发数共同决定这一发的随机流，重放无需同步隐藏的随机数状态。
    const random = seededRng(next.seed + next.shots * 1009)
    const colors = new Set(
      next.grid
        .flat()
        .map((v) => v % ICE)
        .filter((v) => v > 0 && v <= 6),
    )
    const palette = [...colors]
    if (!popped.length && !last && next.untilPush && --next.untilPush === 0) {
      next.offset ^= 1
      next.grid.unshift(colorRow(width(next, 0), palette, random))
      next.untilPush = story ? LEVELS[state.level - 1].push : wavePressure(next.wave)
      pushed = true
    }
    if (center(next, next.grid.length - 1, 0).y + R > WARN_Y || (story && last)) next.status = 'lost'
    else if (last) next.status = 'won'
    if (!bomb) {
      next.current = next.next
      next.next = 0
    }
    if (!colors.has(next.current)) next.current = pickColor(palette, random)
    if (!colors.has(next.next)) next.next = pickColor(palette, random, next.current)
  }
  next.score += points
  return { state: next, ...trace, ...effects, points, tideBonus, pushed, color, bomb, swap, action: { angle, swap, bomb } }
}
