import { describe, expect, it } from 'vitest'
import { LEVELS, isSolved, movePiece, solve } from './huarong'
import { SAVE_KEY, newRun, playMove, readProgress, writeProgress } from './huarongSave'

const [first, second] = LEVELS
const solution = solve(first.board)
const opening = solution[0]

function storageWith(data) {
  const items = new Map([[SAVE_KEY, JSON.stringify(data)]])
  return {
    getItem: (key) => items.get(key) ?? null,
    setItem: (key, value) => items.set(key, value),
  }
}

describe('华容道本机进度', () => {
  it('换关后按关卡 id 恢复各自的棋局、计时和最佳纪录，只存走法再重建历史', () => {
    const storage = storageWith(null)
    const progress = readProgress(storage)
    expect(progress.index).toBe(0)
    expect(progress.runs).toEqual(LEVELS.map((level) => newRun(level)))
    const [a, b] = progress.runs
    for (const move of solution) expect(playMove(a, move)).toBe(true)
    a.best = a.cursor
    a.elapsed = 45
    progress.index = 1
    expect(playMove(b, solve(second.board)[0])).toBe(true)
    b.elapsed = 9
    expect(writeProgress(progress, storage)).toBe(true)

    const raw = JSON.parse(storage.getItem(SAVE_KEY))
    expect(raw.level).toBe(second.id)
    expect(raw.runs[first.id]).toEqual({ moves: solution, cursor: first.par, elapsed: 45, best: first.par })
    const restored = readProgress(storage)
    expect(restored).toEqual(progress)
    expect(isSolved(restored.runs[0].frames[first.par])).toBe(true)
  })

  it('悔棋存档保留重做分支，只有合法的新走法才会截断未来的走法和快照', () => {
    const progress = readProgress(null)
    const run = progress.runs[0]
    for (const move of solution.slice(0, 3)) playMove(run, move)
    run.cursor = 1
    const storage = storageWith(null)
    writeProgress(progress, storage)
    const [restored] = readProgress(storage).runs
    expect(restored).toEqual(run)
    expect(playMove(restored, { piece: 0, dx: 1, dy: 1 })).toBe(false)
    expect(restored).toEqual(run)

    const back = { piece: opening.piece, dx: -opening.dx, dy: -opening.dy }
    expect(playMove(restored, back)).toBe(true)
    expect(restored.cursor).toBe(2)
    expect(restored.moves).toEqual([opening, back])
    expect(restored.frames).toEqual([first.board, movePiece(first.board, opening), first.board])
  })

  it('回放发现非法重做或通关后仍有走法时只重置该关，保留有效最佳纪录', () => {
    for (const moves of [
      [opening, null],
      [...solution, opening],
    ]) {
      const runs = {
        [first.id]: { moves, cursor: 1, best: first.par + 1, elapsed: 20 },
        [second.id]: { moves: [], cursor: 0, best: second.par },
      }
      const progress = readProgress(storageWith({ level: second.id, runs }))
      expect(progress.index).toBe(1)
      expect(progress.runs[0]).toEqual(newRun(first, first.par + 1))
      expect(progress.runs[1]).toEqual(newRun(second, second.par))
    }
  })

  it.each([-1, 0.5, 2])('拒绝超出历史范围或非整数的游标 %s', (cursor) => {
    const runs = { [first.id]: { moves: [opening], cursor, elapsed: 5, best: first.par } }
    expect(readProgress(storageWith({ runs })).runs[0]).toEqual(newRun(first, first.par))
  })

  it('未知关卡回到首关，低于最少步数的纪录和负计时不会影响合法棋局', () => {
    const runs = { [first.id]: { moves: [opening], cursor: 1, best: first.par - 1, elapsed: -2 } }
    const progress = readProgress(storageWith({ level: 'unknown', runs }))
    const expected = newRun(first)
    playMove(expected, opening)
    expect(progress.index).toBe(0)
    expect(progress.runs[0]).toEqual(expected)
  })

  it('损坏 JSON 或存储读写异常仍可继续当局', () => {
    const fail = () => {
      throw new Error('Storage unavailable')
    }
    const blocked = { getItem: fail, setItem: fail }
    const progress = readProgress(blocked)
    expect(progress).toEqual(readProgress(null))
    expect(readProgress({ getItem: () => '{' })).toEqual(progress)
    expect(playMove(progress.runs[0], opening)).toBe(true)
    expect(writeProgress(progress, null)).toBe(false)
    expect(writeProgress(progress, blocked)).toBe(false)
    expect(progress.runs[0].cursor).toBe(1)
  })
})
