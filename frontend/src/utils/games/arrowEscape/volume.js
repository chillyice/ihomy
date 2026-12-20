import { easyLevel } from './rewards'
import { blocker, randomFromSeed } from './board'

const dirs = [
  [1, 0, 0],
  [-1, 0, 0],
  [0, 1, 0],
  [0, -1, 0],
  [0, 0, 1],
  [0, 0, -1],
]

function randomFor(level) {
  let s = 0x74696c65
  for (const c of String(level)) s = Math.imul(s ^ c.charCodeAt(0), 16777619)
  return randomFromSeed(s)
}

// 每个连通形状定义在哪些 [x,y,z] 格放积木，y 正向朝上。
function shape(level, rand) {
  const solid = () => true
  const steps = (_x, y, z) => y + z < 5
  const offset = (x, y, _z) => x !== (Math.floor(y / 2) % 2 ? 0 : 4)
  const tower = (x, y, z) => y < 2 || y === 5 || (x > 0 && x < 4 && z > 0 && z < 4)
  const intro = [
    [[4, 4, 4], solid],
    [[5, 5, 4], steps],
    [[4, 5, 4], solid],
    [[5, 5, 5], (x, y, _z) => x === 0 || x === 4 || y === 0 || y === 4],
    [[5, 5, 5], offset],
    [[5, 6, 5], tower],
    [[5, 5, 5], (x, y, _z) => (x > 0 && x < 4) || (y > 0 && y < 4)],
    [[5, 5, 5], solid],
  ]
  if (level <= intro.length) return intro[level - 1]

  // 按家族轮换阶梯、贯穿孔、错层、塔形与实心体，变换朝向与局部轮廓。
  const center = (v) => v === 2 || v === 3
  const edge = (v) => v === 0 || v === 5
  const forms = [
    [(_x, y, z) => y + z < 7, (_x, y, z) => y < 2 || y + 2 * Math.floor(z / 2) < 6],
    [(x, y, z) => center(x) + center(y) + center(z) < 2, (x, y, _z) => !center(x) || !center(y)],
    [(x, y, _z) => x !== (Math.floor(y / 2) % 2 ? 0 : 5), (x, y, z) => (Math.floor(y / 2) % 2 ? !edge(x) : !edge(z))],
    [
      (x, y, z) => y < 2 || (!edge(x) && !edge(z)) || (y === 5 && (center(x) || center(z))),
      (x, y, z) => y < 2 || y === 5 || (!edge(x) && !edge(z)),
    ],
    [solid],
    [(x, y, _z) => !edge(x) || !edge(y), (x, y, z) => [x, y, z].filter(edge).length < 2],
    [(x, y, z) => !center(x) || y > 3 || (y > 1 && center(z)), (x, y, _z) => y >= 4 || !center(x)],
    [(_x, y, z) => !center(y) || !center(z), (x, _y, z) => !center(x) || !center(z)],
    [(x, y, z) => y < 2 || (!edge(x) && !edge(z)) || center(x) || center(z), (x, y, z) => y === 0 || y === 5 || (!center(x) && !center(z))],
    [solid],
  ]
  const family = forms[(level - 9) % forms.length]
  const mask = family[Math.floor(rand() * family.length)]
  const swap = rand() < 0.5,
    mirror = rand() < 0.5
  const size = mask === solid && rand() < 0.45 ? [6, 5, 6] : [6, 6, 6]
  return [
    size,
    (x, y, z) => {
      if (mirror) x = 5 - x
      return swap ? mask(z, y, x) : mask(x, y, z)
    },
  ]
}

// 射线按出口到内部排列，只列出实际体素，空洞两侧能相互阻挡，却不能合并为长条。
function geometry(size, mask) {
  const [nx, ny, nz] = size,
    cells = [],
    lines = []
  let n = 0
  for (let z = 0; z < nz; z++)
    for (let y = 0; y < ny; y++)
      for (let x = 0; x < nx; x++) {
        const occupied = mask(x, y, z)
        cells.push(occupied ? [x, y, z] : null)
        if (occupied) n++
      }
  dirs.forEach((dir, k) => {
    const a = k >> 1,
      step = -dir[a] * [1, nx, nx * ny][a]
    for (let i = 0; i < cells.length; i++) {
      const axisIndex = Math.floor(i / Math.abs(step)) % size[a]
      if (axisIndex !== (dir[a] > 0 ? size[a] - 1 : 0)) continue
      const ids = Array.from({ length: size[a] }, (_, j) => i + j * step).filter((j) => cells[j])
      if (!ids.length) continue
      const sides = cells[ids[0]].filter((v, b) => b !== a && v === size[b] - 1).length
      lines.push({ k, ids, sides, step })
    }
  })
  return { size, cells, lines, n }
}

// 每次从当前畅通的射线剥离一条积木，构造顺序本身就是可行解。
function build(geo, level, rand) {
  const { size, cells, lines, n } = geo
  const depth = new Uint16Array(cells.length),
    axis = new Uint8Array(cells.length)
  const pieces = [],
    counts = Array(6).fill(0),
    faceArrows = Array(6).fill(0)
  const merges = Math.floor(n * (level === 1 ? 0.4375 : (easyLevel(level) ? 0.49 : 0.32) + 0.02 * rand()))
  const target = Math.round((n - merges) * ((easyLevel(level) && level > 1 ? 0.16 : 0.078) + 0.085 / Math.sqrt(level)))
  const options = new Array(lines.length * 3)
  let left = n,
    saved = 0,
    free = 0,
    visibleFree = 0,
    layers = 0,
    sumDepth = 0
  while (left) {
    // 留几条起始通道，随后偏好有多层阻挡且需要切换方向的组合。
    const open = !free || (free < target && rand() < (1.8 * (target - free)) / (left * 0.58))
    let total = 0,
      count = 0
    for (let pass = 0; pass < 2 && !count; pass++) {
      for (const line of lines) {
        const { k, ids, sides, step } = line
        const a = k >> 1
        let start = 0,
          d = 0,
          blockerAxis = -1
        while (start < ids.length && depth[ids[start]]) {
          const j = ids[start++]
          if (depth[j] > d) {
            d = depth[j]
            blockerAxis = axis[j]
          }
        }
        if (start === ids.length || (!pass && open !== (d === 0))) continue
        let weight = (1 + sides * 0.6) / (1 + counts[k] * 0.4)
        if (!d) weight *= sides ? 3 : level === 1 ? 0.21 : 0.9
        else {
          const f = d / layers
          weight *= (0.12 + f * f * f * f) * (a === blockerAxis ? 0.18 : 1)
        }
        const remaining = merges - saved,
          ratio = remaining / left
        const cap = Math.min(3, 1 + remaining, ids.length - start)
        for (let len = 1; len <= cap; len++) {
          const tail = ids[start + len - 1]
          if (depth[tail] || tail !== ids[start] + step * (len - 1)) break
          let w = weight
          if (cells[ids[start]][a] === size[a] - 1 || cells[tail][a] === size[a] - 1) w *= 0.58
          if (len === 1) w *= Math.max(0.025, 1 - 2 * ratio)
          if (len === 2) w *= 2.1 * ratio
          if (len === 3) w *= 0.62 * ratio
          total += w
          const o = options[count] || (options[count] = {})
          o.line = line
          o.start = start
          o.len = len
          o.d = d
          o.total = total
          count++
        }
      }
    }
    const draw = rand() * total
    let pick = 0
    while (pick + 1 < count && options[pick].total <= draw) pick++
    const {
      line: { ids, k, sides },
      start,
      len,
      d,
    } = options[pick]
    const points = []
    for (let j = start + len - 1; j >= start; j--) {
      const i = ids[j]
      depth[i] = d + 1
      axis[i] = k >> 1
      points.push(cells[i])
    }
    for (let b = 0; b < 3; b++)
      if (b !== k >> 1) {
        if (points[0][b] === size[b] - 1) faceArrows[b * 2]++
        if (points[0][b] === 0) faceArrows[b * 2 + 1]++
      }
    if (!d) {
      free++
      if (sides) visibleFree++
    }
    counts[k]++
    layers = Math.max(layers, d + 1)
    sumDepth += d + 1
    saved += len - 1
    left -= len
    pieces.push({ id: pieces.length, points, dir: dirs[k].slice() })
  }
  const front = faceArrows.filter((_, k) => !(k % 2))
  const score =
    Math.min(...front) * 2 +
    front.reduce((a, b) => a + b) +
    Math.min(...faceArrows) +
    Math.min(...counts) * 1.5 +
    layers * 2.5 +
    (sumDepth / pieces.length) * 2 -
    Math.abs(free - target) * 5 -
    (merges - saved) * 2 -
    Math.max(0, Math.ceil(target * 0.72) - visibleFree) * 8
  return { size, pieces, score }
}

function create(level) {
  const rand = randomFor(level)
  const geo = geometry(...shape(level, rand))
  let best
  for (let i = 0; i < (level === 1 ? 24 : 4); i++) {
    const candidate = build(geo, level, rand)
    if (!best || candidate.score > best.score) best = candidate
  }
  return { size: best.size, pieces: best.pieces }
}

export const Volume = { create, blocker }
