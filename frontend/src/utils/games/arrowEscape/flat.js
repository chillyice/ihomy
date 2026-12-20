import { easyLevel } from './rewards'
import { blocker, randomFromSeed } from './board'

function create(level) {
  const size = [3, 5, 8, 12, 17, 23, 30, 38].filter((n) => n <= level).length
  const cols = 17 + size,
    rows = 15 + size,
    total = cols * rows
  // 轮换密集短线和长折线，关数越高棋盘越大。
  const easy = easyLevel(level)
  const style = level === 1 ? 0 : easy ? 2 : -2
  const desired = total * (0.112 - style * 0.011)
  const minDepth = easy ? 11 + size : 16 + size
  const random = randomFromSeed(Math.imul(level, 0x9e3779b1) + Math.floor(level / 4294967296))
  const stride = cols + 2,
    steps = [1, stride, -1, -stride]
  const starts = [],
    dirs = []
  for (let y = 1; y <= rows; y++) {
    starts.push(y * stride + 1, y * stride + cols)
    dirs.push(2, 0)
  }
  for (let x = 1; x <= cols; x++) {
    starts.push(stride + x, rows * stride + x)
    dirs.push(3, 1)
  }

  // 按可消除顺序铺设，每个箭头朝向的通道只允许出现已铺设的线或永久空格。
  function generate() {
    // -2 为外框，-1 为待填格，-3 为永久空格，非负数为箭头编号。
    const grid = new Int16Array(stride * (rows + 2)).fill(-2)
    for (let y = 1; y <= rows; y++) grid.fill(-1, y * stride + 1, y * stride + 1 + cols)
    const pieces = [],
      depths = [],
      counts = [0, 0, 0, 0]
    const cursors = starts.slice(),
      before = new Int16Array(starts.length)
    let filled = 0,
      free = 0,
      short = 0,
      straight = 0,
      turns = 0,
      longest = 0,
      depth = 0
    while (!easy || level === 1 || filled < total * 0.72) {
      let h = 0,
        dir = 0,
        dependency = 0,
        gap = 0,
        score = -Infinity
      const target = 5 + style + Math.floor(random() * (8 + style * 2) + random() * 5)
      // 从四边向内扫描，缓存每条射线已走过的前缀及最深的依赖层数。
      for (let i = 0; i < starts.length; i++) {
        const d = dirs[i],
          step = -steps[d]
        let q = cursors[i],
          dep = before[i]
        while (grid[q] !== -1 && grid[q] !== -2) {
          if (grid[q] >= 0) dep = Math.max(dep, depths[grid[q]])
          q += step
        }
        cursors[i] = q
        before[i] = dep
        if (grid[q] === -2) continue
        let skip = 0
        if (grid[q + step] !== -1) {
          skip = q
          q += step
          while (grid[q] !== -1 && grid[q] !== -2) {
            if (grid[q] >= 0) dep = Math.max(dep, depths[grid[q]])
            q += step
          }
          if (grid[q] === -2 || grid[q + step] !== -1) continue
        }
        const s =
          random() * 3 - counts[d] * 0.29 - (skip ? 1.12 : 0) + (dep ? (free >= (easy && level > 1 ? 6 : 3) ? 2.3 : 0) + dep * 0.075 : 0)
        if (s > score) {
          score = s
          h = q
          dir = d
          dependency = dep
          gap = skip
        }
      }
      if (!h) break
      const id = pieces.length
      let k = (dir + 2) % 4,
        p = h + steps[k],
        run = 1,
        bends = 0
      const path = [h, p]
      grid[h] = grid[p] = id
      while (path.length < target) {
        let next = -1,
          chance = 0
        for (let r = 0; r < 4; r++) {
          const q = p + steps[r]
          if (grid[q] !== -1 || q === gap) continue
          let weight = r === k ? (run >= 5 ? 0.85 : run === 1 ? 5 : 1.95) : 1
          for (let j = 0; j < 4; j++) if (q + steps[j] !== p && grid[q + steps[j]] === id) weight *= 0.045
          chance += weight
          if (random() * chance < weight) next = r
        }
        if (next < 0 || (chance < 0.1 && path.length > 3)) break
        if (next === k) run++
        else {
          run = 1
          bends++
        }
        k = next
        p += steps[k]
        path.push(p)
        grid[p] = id
      }
      if (path.length < 3) {
        grid[h] = -3
        grid[p] = -1
        continue
      }
      if (gap) grid[gap] = -3
      counts[dir]++
      depths.push(dependency + 1)
      depth = Math.max(depth, dependency + 1)
      if (!dependency) free++
      if (!bends) straight++
      turns += bends
      if (path.length < 5) short++
      filled += path.length
      longest = Math.max(longest, path.length)
      pieces.push({ id, points: path.reverse().map((i) => [(i % stride) - 1, Math.floor(i / stride) - 1]) })
    }
    const n = pieces.length
    const penalty =
      Math.abs(filled - total * (easy && level > 1 ? 0.74 : 0.9)) * 0.58 +
      Math.abs(n - desired) * 1.6 +
      Math.abs(free - (easy && level > 1 ? 7 : 4)) * 2 +
      Math.max(0, short - n * 0.25) +
      Math.max(0, straight - n * 0.24) +
      Math.max(0, n * 2 - turns) * 0.8 +
      (Math.max(...counts) - Math.min(...counts)) +
      Math.max(0, 14 + style * 2 - longest) +
      Math.max(0, minDepth - depth) * 3.2 +
      Math.max(0, Math.floor(total * (easy && level > 1 ? 0.052 : 0.087)) - n) * 50
    return { penalty, board: { cols, rows, pieces } }
  }
  let winner = generate()
  for (let i = 1; i < 6; i++) {
    const next = generate()
    if (next.penalty < winner.penalty) winner = next
  }
  return winner.board
}

export const Flat = { create, blocker }
