import { describe, expect, it } from 'vitest'
import { PETLINK_LEVEL_TIME } from './petlinkDifficulty'
import { PETLINK_CELLS, parsePetLinkState, serializePetLinkState, typeCountOf } from './petlinkSave'

/** 造一份合法棋盘:70 对牌,类型在 1..maxType 之间 */
const makeBoard = (level = 3) => {
  const maxType = typeCountOf(level)
  const board = []
  for (let pair = 0; pair < PETLINK_CELLS / 2; pair++) {
    const type = (pair % maxType) + 1
    board.push({ id: pair * 2 + 1, type }, { id: pair * 2 + 2, type })
  }
  return board
}

const baseState = (overrides = {}) => ({
  board: makeBoard(),
  score: 120,
  level: 3,
  difficulty: 'normal',
  shufflesLeft: 6,
  timeLeft: 90,
  paused: false,
  ...overrides,
})

describe('typeCountOf', () => {
  it('第 1 关 30 种、第 2 关 35 种、第 3 关起 40 种', () => {
    expect(typeCountOf(1)).toBe(30)
    expect(typeCountOf(2)).toBe(35)
    expect(typeCountOf(3)).toBe(40)
    expect(typeCountOf(9)).toBe(40)
  })
})

describe('serializePetLinkState', () => {
  it('只保留存档字段并把 paused 归一为布尔', () => {
    const saved = serializePetLinkState({ ...baseState(), paused: undefined, hintsLeft: 1, extra: 'x' })
    expect(Object.keys(saved).sort()).toEqual(['board', 'difficulty', 'level', 'paused', 'score', 'shufflesLeft', 'timeLeft'])
    expect(saved.paused).toBe(false)
    expect(saved.extra).toBeUndefined()
  })

  it('棋盘逐格浅拷贝,后续原位移动不会改到已写出的对象', () => {
    const board = makeBoard(3)
    const saved = serializePetLinkState(baseState({ board }))
    board[0].type = 40
    expect(saved.board[0].type).not.toBe(40)
  })
})

describe('parsePetLinkState', () => {
  it.each([
    [undefined, 19, 'normal', 14],
    [undefined, 0, 'normal', 0],
    ['normal', 7, 'normal', 7],
    ['easy', 19, 'easy', 19],
    ['easy', 5, 'easy', 5],
    ['hard', 2, 'hard', 2],
  ])('迁移旧存档的难度 %s 和余重排 %i', (difficulty, shufflesLeft, expectedDifficulty, lives) => {
    const old = baseState({ level: 9, difficulty, shufflesLeft })
    if (difficulty) old.hintsLeft = difficulty === 'hard' ? 1 : null
    const migrated = parsePetLinkState(old)
    expect(migrated).toMatchObject({ difficulty: expectedDifficulty, shufflesLeft: lives, timeLeft: old.timeLeft })
    expect(migrated).not.toHaveProperty('hintsLeft')
    expect(parsePetLinkState(serializePetLinkState(migrated))).toEqual(migrated)
  })

  it.each([
    ['easy', 180, 12],
    ['normal', 180, 6],
    ['hard', 180, 3],
    ['hard', 1, 0],
  ])('保留 %s 的时间 %i 和生命 %i', (difficulty, timeLeft, shufflesLeft) => {
    const progress = { difficulty, timeLeft, shufflesLeft }
    const saved = serializePetLinkState(baseState(progress))
    expect(parsePetLinkState(JSON.parse(JSON.stringify(saved)))).toMatchObject(progress)
  })

  it.each([
    { difficulty: 'easy', timeLeft: 181 },
    { difficulty: 'easy', shufflesLeft: 15 },
    { difficulty: 'normal', shufflesLeft: 9 },
    { difficulty: 'hard', shufflesLeft: 6 },
    { difficulty: 'hard', shufflesLeft: 1.5 },
    { difficulty: undefined, shufflesLeft: 9 },
    { difficulty: 'easy', hintsLeft: null, level: 9, shufflesLeft: 20 },
    { difficulty: 'hard', hintsLeft: 1, shufflesLeft: 2, timeLeft: 101 },
    { difficulty: 'training' },
    { difficulty: 'constructor' },
    { difficulty: null },
  ])('拒绝无效的难度、时间或生命数 %j', (progress) => {
    expect(parsePetLinkState(baseState(progress))).toBeNull()
  })

  it.each([
    ['easy', 12],
    ['normal', 6],
    ['hard', 3],
  ])('%s 难度从首关到第九关每关增一命，恢复仅保留余量', (difficulty, initialLives) => {
    for (let level = 1; level <= 9; level++) {
      const max = initialLives + level - 1
      const state = baseState({ board: makeBoard(level), difficulty, level })
      expect(parsePetLinkState({ ...state, shufflesLeft: max }).shufflesLeft).toBe(max)
      expect(parsePetLinkState({ ...state, shufflesLeft: max - 2 }).shufflesLeft).toBe(max - 2)
      expect(parsePetLinkState({ ...state, shufflesLeft: max + 1 })).toBeNull()
    }
  })

  it('合法存档恢复成功并带出 maxId', () => {
    const parsed = parsePetLinkState(baseState())
    expect(parsed).not.toBeNull()
    expect(parsed.board).toHaveLength(PETLINK_CELLS)
    expect(parsed.maxId).toBe(PETLINK_CELLS)
    expect(parsed.score).toBe(120)
    expect(parsed.level).toBe(3)
    expect(parsed.shufflesLeft).toBe(6)
    expect(parsed.timeLeft).toBe(90)
    expect(parsed.paused).toBe(false)
  })

  it('paused 缺省按 false,非布尔真值按 true', () => {
    expect(parsePetLinkState(baseState({ paused: undefined })).paused).toBe(false)
    expect(parsePetLinkState(baseState({ paused: 1 })).paused).toBe(true)
  })

  it('棋盘长度不对直接当坏档', () => {
    expect(parsePetLinkState(baseState({ board: makeBoard().slice(1) }))).toBeNull()
  })

  it('空盘不续档(通常刚要过关)', () => {
    expect(parsePetLinkState(baseState({ board: new Array(PETLINK_CELLS).fill(null) }))).toBeNull()
  })

  it('牌数为奇数不续档', () => {
    const board = makeBoard()
    board[0] = null
    expect(parsePetLinkState(baseState({ board }))).toBeNull()
  })

  it('宠物不成对不续档', () => {
    const board = makeBoard()
    board[0] = { id: 1, type: 40 }
    expect(parsePetLinkState(baseState({ board }))).toBeNull()
  })

  it('宠物类型超过当前关卡上限不续档', () => {
    const board = makeBoard(1)
    board[0] = { id: 1, type: 31 }
    board[1] = { id: 2, type: 31 }
    expect(parsePetLinkState(baseState({ board, level: 1 }))).toBeNull()
  })

  it('时间必须落在 1~180 秒', () => {
    expect(parsePetLinkState(baseState({ timeLeft: 0 }))).toBeNull()
    expect(parsePetLinkState(baseState({ timeLeft: PETLINK_LEVEL_TIME + 1 }))).toBeNull()
    expect(parsePetLinkState(baseState({ timeLeft: 1.5 }))).toBeNull()
    expect(parsePetLinkState(baseState({ timeLeft: PETLINK_LEVEL_TIME }))).not.toBeNull()
  })

  it('关卡 / 分数 / 重排数非法都不续档', () => {
    expect(parsePetLinkState(baseState({ level: 0 }))).toBeNull()
    expect(parsePetLinkState(baseState({ level: 10 }))).toBeNull()
    expect(parsePetLinkState(baseState({ score: -1 }))).toBeNull()
    expect(parsePetLinkState(baseState({ score: 1.5 }))).toBeNull()
    expect(parsePetLinkState(baseState({ shufflesLeft: -1 }))).toBeNull()
  })

  it('牌对象缺字段/类型非法不续档', () => {
    const board = makeBoard()
    board[2] = { id: 3 }
    expect(parsePetLinkState(baseState({ board }))).toBeNull()

    const board2 = makeBoard()
    board2[2] = { id: 3, type: 0 }
    expect(parsePetLinkState(baseState({ board: board2 }))).toBeNull()
  })

  it('非对象输入不抛错', () => {
    expect(parsePetLinkState(null)).toBeNull()
    expect(parsePetLinkState([])).toBeNull()
    expect(parsePetLinkState('x')).toBeNull()
  })
})
