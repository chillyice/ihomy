import { comboTune } from '@/views/games/arrowEscape/sounds'
import { assert, describe, expect, it } from 'vitest'
import { Flat, Volume } from './index'

// 用独立占位表校验边界、连续性和无重叠。按同轴位置独立计算阻挡者，
// 每轮移除所有畅通的块，直到清空或检测到循环依赖。
function verify(game, board) {
  const size = board.size ?? [board.cols, board.rows]
  const grid = new Map()
  const pieces = board.pieces
  for (const [index, piece] of pieces.entries()) {
    assert.equal(piece.id, index)
    if (game === Flat) assert.isAtLeast(piece.points.length, 3)
    else {
      assert.isAtLeast(piece.points.length, 1)
      assert.isAtMost(piece.points.length, 3)
      assert.equal(piece.dir.length, 3)
      assert.equal(Math.hypot(...piece.dir), 1)
    }
    for (const [i, p] of piece.points.entries()) {
      assert.equal(p.length, size.length)
      assert.isTrue(p.every((v, k) => Number.isInteger(v) && v >= 0 && v < size[k]))
      assert.isFalse(grid.has(p.join()))
      grid.set(p.join(), piece.id)
      if (i === 0) continue
      const step = p.map((v, k) => v - piece.points[i - 1][k])
      assert.equal(Math.hypot(...step), 1)
      if (piece.dir) assert.deepEqual(step, piece.dir)
    }
  }

  // 根据候选格与头部的相对位置计算距离，不依赖游戏的射线缓存。
  const occupied = pieces.flatMap(({ id, points }) => points.map((point) => ({ id, point })))
  const rays = pieces.map(({ points, dir }) => {
    const head = points.at(-1),
      previous = points.at(-2)
    const forward = dir ?? head.map((v, k) => v - previous[k])
    const axis = forward.findIndex(Boolean)
    const hits = []
    for (const { id, point } of occupied) {
      if (!point.every((v, k) => k === axis || v === head[k])) continue
      const distance = (point[axis] - head[axis]) * forward[axis]
      if (distance > 0) hits.push({ id, distance })
    }
    return hits.sort((a, b) => a.distance - b.distance)
  })

  const alive = new Set(pieces.map((p) => p.id))
  let depth = 0,
    free = 0
  while (alive.size) {
    const movable = []
    for (const id of alive) {
      const expected = rays[id].find((hit) => alive.has(hit.id)) ?? null
      assert.deepEqual(game.blocker(board, alive, id), expected)
      if (!expected) movable.push(id)
    }
    assert.isAbove(movable.length, 0, '存在无法清除的循环阻挡')
    if (!depth) free = movable.length
    depth++
    for (const id of movable) alive.delete(id)
  }
  return { depth, free, occupied: grid.size }
}

describe('箭头消除 · 关卡生成', () => {
  it.each([1, 2, 3, 4, 12, 23, 38, 4294967297])('平面第 %i 关路径连续且可全部消除', (level) => {
    const board = Flat.create(level)
    const stats = verify(Flat, board)
    expect(stats.depth).toBeGreaterThan(1)
    if (level === 1) {
      expect([board.cols, board.rows]).toEqual([17, 15])
      expect(stats.depth).toBeGreaterThanOrEqual(10)
      expect(stats.free).toBeGreaterThanOrEqual(3)
      expect(stats.free).toBeLessThanOrEqual(5)
    }
    if (level >= 38) expect([board.cols, board.rows]).toEqual([25, 23])
  })

  it.each([1, 2, 4, 5, 6, 7, 10, 13, 4294967297])('立体第 %i 关积木无重叠且可全部消除', (level) => {
    const board = Volume.create(level)
    const stats = verify(Volume, board)
    expect(stats.depth).toBeGreaterThan(1)
    if (level === 1) {
      expect(board.size).toEqual([4, 4, 4])
      expect(stats.occupied).toBe(64)
      expect(stats.depth).toBeGreaterThanOrEqual(12)
      expect(stats.free).toBeGreaterThanOrEqual(5)
      expect(stats.free).toBeLessThanOrEqual(7)
    }
    if (level === 4) {
      // 方孔沿 z 轴贯通，中间三格始终为空。
      expect(stats.occupied).toBe(80)
      expect(board.pieces.every((p) => p.points.every(([x, y]) => x === 0 || y === 0 || x === 4 || y === 4))).toBe(true)
    }
  })

  it('相邻平面关的线条密度有明显起伏', () => {
    const density = (n) => {
      const b = Flat.create(n)
      return b.pieces.flatMap((p) => p.points).length / (b.cols * b.rows)
    }
    for (const n of [3, 11, 39]) expect(density(n + 1)).toBeGreaterThan(density(n) + 0.05)
  })
  it('连击逐步升调并叠加和声，最高档不会回落', () => {
    for (let i = 2; i <= 12; i++) expect(comboTune(i)[0][0]).toBeGreaterThan(comboTune(i - 1)[0][0])
    expect([1, 4, 8, 12].map((i) => comboTune(i).length)).toEqual([2, 3, 4, 5])
    expect(comboTune(90)).toEqual(comboTune(12))
  })
  it('仅凭保存的关号即可还原相同的题面', () => {
    for (const game of [Flat, Volume]) {
      const first = game.create(9)
      expect(game.create(10)).not.toEqual(first)
      expect(game.create(9)).toEqual(first)
    }
  })
})

describe('箭头消除 · 阻挡顺序', () => {
  function check(game, board) {
    const alive = new Set([0, 1, 2])
    expect(game.blocker(board, alive, 0)).toEqual({ id: 1, distance: 1 })
    alive.delete(1)
    expect(game.blocker(board, alive, 0)).toEqual({ id: 2, distance: 4 })
    alive.delete(2)
    expect(game.blocker(board, alive, 0)).toBeNull()
    alive.add(1)
    expect(game.blocker(board, alive, 0)).toEqual({ id: 1, distance: 1 })
  }
  it('平面箭头的尾部、折线中段都可以挡路', () => {
    check(Flat, {
      cols: 7,
      rows: 5,
      pieces: [
        {
          id: 0,
          points: [
            [0, 2],
            [1, 2],
            [2, 2],
          ],
        },
        {
          id: 1,
          points: [
            [3, 2],
            [3, 1],
            [4, 1],
          ],
        },
        {
          id: 2,
          points: [
            [6, 1],
            [6, 2],
            [6, 3],
          ],
        },
      ],
    })
  })
  it('立体长条沿负轴前进时仍能检测到孔洞另一侧的积木', () => {
    check(Volume, {
      size: [3, 3, 6],
      pieces: [
        {
          id: 0,
          points: [
            [1, 1, 5],
            [1, 1, 4],
          ],
          dir: [0, 0, -1],
        },
        { id: 1, points: [[1, 1, 3]], dir: [1, 0, 0] },
        {
          id: 2,
          points: [
            [1, 0, 0],
            [1, 1, 0],
          ],
          dir: [0, 1, 0],
        },
      ],
    })
  })
})
