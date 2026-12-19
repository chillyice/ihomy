import { describe, expect, it } from 'vitest'
import { LEVELS, getMoves, movePiece } from './huarong'
import { direction, dragOffset, snapMove, targetPosition } from './huarongInput'

const first = LEVELS[0].board
const classic = LEVELS.at(-1).board

describe('华容道拖动和吸附', () => {
  it('只跟随位移更大的轴，最多滑到合法的最远一格', () => {
    const soldier = getMoves(classic, 8)
    const general = getMoves(first, 3)
    expect(dragOffset(soldier, 0.6, -0.3)).toEqual({ dx: 0.6, dy: 0 })
    expect(dragOffset(soldier, 3.2, 0)).toEqual({ dx: 2, dy: 0 })
    expect(dragOffset(general, 0.2, -0.8)).toEqual({ dx: 0, dy: -0.8 })
    expect(dragOffset(general, 0, -2.5)).toEqual({ dx: 0, dy: -1 })
  })

  it('禁行方向不会改走次轴，反向、轻微抖动和被围住的棋子都不落步', () => {
    for (const [piece, dx, dy] of [
      [8, 0.6, 1],
      [8, -1, 0],
      [8, 0.25, 0],
      [0, 0, 1],
    ]) {
      const offset = dragOffset(getMoves(classic, piece), dx, dy)
      expect(movePiece(classic, snapMove(piece, offset))).toBeNull()
    }
  })

  it('短划吸附一格，越过一格半吸附两格，左右和上下使用相同阈值', () => {
    for (const sign of [-1, 1]) {
      for (const [distance, steps] of [
        [0.26, 1],
        [1.49, 1],
        [1.5, 2],
      ]) {
        expect(snapMove(8, { dx: sign * distance, dy: 0 })).toEqual({ piece: 8, dx: sign * steps, dy: 0 })
        expect(snapMove(4, { dx: 0, dy: sign * distance })).toEqual({ piece: 4, dx: 0, dy: sign * steps })
      }
    }
  })
})

describe('华容道箭头点击范围', () => {
  it.each([
    ['竖将上移', first, 3, 0, -1, 'up', 75, 0, 25, 20],
    ['竖将右移', LEVELS[1].board, 2, 1, 0, 'right', 50, 0, 25, 40],
    ['关羽左移', LEVELS[3].board, 1, -1, 0, 'left', 0, 80, 25, 20],
    ['关羽下移', [5, 13, 0, 3, 8, 11, 1, 2, 16, 19], 1, 0, 1, 'down', 25, 80, 50, 20],
    ['曹操下移', [9, 5, 4, 3, 12, 11, 0, 1, 2, 19], 0, 0, 1, 'down', 25, 80, 50, 20],
    ['曹操右移', [12, 10, 4, 5, 2, 3, 0, 1, 15, 19], 0, 1, 0, 'right', 50, 60, 25, 40],
    ['兵右移一格', classic, 8, 1, 0, 'right', 25, 80, 25, 20],
    ['兵右移两格', classic, 8, 2, 0, 'right', 50, 80, 25, 20],
  ])('%s只覆盖前沿的目标空位', (_, board, piece, dx, dy, arrow, left, top, width, height) => {
    const move = { piece, dx, dy }
    expect(getMoves(board, piece)).toContainEqual(move)
    expect(direction(move)).toBe(arrow)
    expect(targetPosition(board, move)).toEqual({ left: left + '%', top: top + '%', width: width + '%', height: height + '%' })
  })
})
