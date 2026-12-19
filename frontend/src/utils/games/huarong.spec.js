import { describe, expect, it } from 'vitest'
import { LEVELS, PIECES, getMoves, isSolved, isValidBoard, movePiece, solve } from './huarong'

const first = LEVELS[0].board
const classic = LEVELS.at(-1).board

describe('华容道棋盘和滑动', () => {
  it('横刀立马只有四兵能动，沿同一直线滑两格也只走一步', () => {
    const board = Object.freeze([...classic])
    const slide = { piece: 8, dx: 2, dy: 0 }
    expect(getMoves(board)).toHaveLength(6)
    expect(getMoves(board, 8)).toEqual([{ piece: 8, dx: 1, dy: 0 }, slide])
    expect(getMoves(board, 0)).toEqual([])
    const next = movePiece(board, slide)
    expect(next).toEqual([1, 9, 0, 3, 8, 11, 13, 14, 18, 19])
    expect(movePiece(next, { ...slide, dx: -2 })).toEqual(board)
  })

  it('不能斜走、跳过中间的兵、把宽棋子挤进单格空位或原地踏步', () => {
    for (const move of [
      { piece: 7, dx: 1, dy: 1 },
      { piece: 7, dx: 2, dy: 0 },
      { piece: 0, dx: 0, dy: 1 },
      { piece: 9, dx: 0, dy: 0 },
      { piece: 9, dx: -0.5, dy: 0 },
      { piece: '9', dx: -1, dy: 0 },
      { piece: 10, dx: -1, dy: 0 },
      null,
    ]) {
      expect(movePiece(first, move)).toBeNull()
    }
  })

  it('左右两侧的兵不能横移到相邻行的空位', () => {
    const board = [1, 17, 0, 3, 9, 10, 8, 11, 16, 19]
    expect(isValidBoard(board)).toBe(true)
    expect(movePiece(board, { piece: 7, dx: 1, dy: 0 })).toBeNull()
    expect(movePiece(board, { piece: 8, dx: -1, dy: 0 })).toBeNull()
  })

  it('拒绝残缺、重叠、越界和非整数的存档', () => {
    for (const board of [
      null,
      {},
      [13],
      [...first, 17],
      first.with(0, 13),
      first.with(0, 3),
      first.with(0, 17),
      first.with(9, -1),
      first.with(9, 20),
      first.with(9, 18.5),
      first.with(9, '18'),
    ]) {
      expect(isValidBoard(board)).toBe(false)
      expect(isSolved(board)).toBe(false)
      expect(getMoves(board)).toEqual([])
      expect(solve(board)).toBeNull()
    }
  })
})

describe('华容道最短路提示', () => {
  it('首关依次挪开右侧两将和底兵，最后曹操走到正中出口', () => {
    expect(solve(first)).toEqual([
      { piece: 3, dx: 0, dy: -1 },
      { piece: 5, dx: 0, dy: -1 },
      { piece: 9, dx: 1, dy: 0 },
      { piece: 0, dx: 0, dy: 1 },
    ])
  })

  it('可以从偏离最优路线的局面继续求解，也能识别无解局面', () => {
    const detour = movePiece(first, { piece: 9, dx: -1, dy: 0 })
    const path = solve(detour)
    expect(isSolved(path.reduce(movePiece, detour))).toBe(true)
    const impossible = [0, 2, 6, 7, 8, 14, 9, 13, 15, 16]
    expect(getMoves(impossible).length).toBeGreaterThan(0)
    expect(solve(impossible)).toBeNull()
  })

  it.each(LEVELS)('第 $id 关的最短解为 $par 步，回放时保留棋子身份', ({ board, par }) => {
    const path = solve(board)
    expect(path).toHaveLength(par)
    let current = board
    for (const move of path) {
      const next = movePiece(current, move)
      expect(isValidBoard(next)).toBe(true)
      expect(next).toEqual(current.with(move.piece, current[move.piece] + move.dx + move.dy * 4))
      current = next
    }
    expect(PIECES[path.at(-1).piece].id).toBe('cao')
    expect(current[0]).toBe(13)
    expect(isSolved(current)).toBe(true)
    expect(getMoves(current)).toEqual([])
    expect(solve(current)).toEqual([])
  })
})
