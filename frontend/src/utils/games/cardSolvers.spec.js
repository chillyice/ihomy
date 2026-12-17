import { describe, it, expect } from 'vitest'
import { STATUS, SUITS } from './solitaire'
import * as klondike from './solitaire'
import * as spider from './spider'
import * as freecell from './freecell'
import { solveKlondike } from './solitaireSolver'
import { solveSpider } from './spiderSolver'
import { solveFreeCell } from './freecellSolver'
import { REPLAY_MAX_STEP_MS, REPLAY_MIN_STEP_MS, replayStepDelay, verifyReplay } from './cardReplay'

const card = (suit, rank, faceUp = true, id = SUITS.indexOf(suit) * 13 + rank - 1) => ({ id, suit, rank, faceUp })

function klondikeState(foundations) {
  return {
    stock: [],
    waste: [],
    foundations,
    tableau: [[], [], [], [], [], [], []],
    moves: 0,
    score: 0,
    drawCount: 1,
    status: STATUS.PLAYING,
  }
}

function freecellState(foundations) {
  return {
    tableau: Array.from({ length: 8 }, () => []),
    freeCells: Array.from({ length: 4 }, () => null),
    foundations,
    moves: 0,
    score: 0,
    status: STATUS.PLAYING,
  }
}

function spiderState(tableau, completed = 7) {
  return {
    difficulty: 1,
    stock: [],
    tableau,
    completed,
    moves: 0,
    score: 0,
    status: STATUS.PLAYING,
  }
}

const fullFoundations = () =>
  SUITS.reduce((acc, suit) => {
    acc[suit] = Array.from({ length: 13 }, (_, i) => card(suit, i + 1))
    return acc
  }, {})

describe('破局回放工具', () => {
  it('步数越多单步间隔越短,并夹在上下限之间', () => {
    expect(replayStepDelay(100)).toBe(50)
    expect(replayStepDelay(10000)).toBe(REPLAY_MIN_STEP_MS)
    expect(replayStepDelay(1)).toBe(REPLAY_MAX_STEP_MS)
    expect(replayStepDelay(0)).toBe(REPLAY_MAX_STEP_MS)
  })

  it('非法步或未通关的解法校验失败', () => {
    const state = klondikeState({ ...fullFoundations(), C: [card('C', 1)] })
    const apply = (s, step) => (step.kind === 'draw' ? klondike.drawStock(s) : klondike.move(s, step.from, step.to))
    expect(verifyReplay(state, [{ kind: 'draw' }], apply, klondike.isWon)).toBeNull()
    expect(verifyReplay(null, [], apply, klondike.isWon)).toBeNull()
    expect(verifyReplay({ ...state, status: STATUS.LOST }, [], apply, klondike.isWon)).toBeNull()
  })
})

describe('接龙求解器', () => {
  it('求解并回放到通关,随后可标记判负', () => {
    const foundations = fullFoundations()
    foundations.C = foundations.C.slice(0, 12)
    const state = klondikeState(foundations)
    state.tableau[0] = [card('C', 13)]
    const steps = solveKlondike(state)
    expect(steps).toBeTruthy()
    expect(steps.length).toBeGreaterThan(0)
    const final = verifyReplay(
      state,
      steps,
      (s, step) => (step.kind === 'draw' ? klondike.drawStock(s) : klondike.move(s, step.from, step.to)),
      klondike.isWon,
    )
    expect(final?.status).toBe(STATUS.WON)
    expect({ ...final, status: STATUS.LOST }.status).toBe(STATUS.LOST)
  })

  it('已通关返回空解法;非进行中局面返回 null', () => {
    const won = klondikeState(fullFoundations())
    expect(solveKlondike(won)).toEqual([])
    expect(solveKlondike({ ...won, status: STATUS.WON })).toBeNull()
    expect(solveKlondike({ ...won, status: STATUS.LOST })).toBeNull()
  })
})

describe('蜘蛛纸牌求解器', () => {
  it('补最后一张凑满八组并回放到通关', () => {
    const run = Array.from({ length: 12 }, (_, i) => card('S', 13 - i, true, i))
    const ace = card('S', 1, true, 12)
    const state = spiderState([run, [ace], ...Array.from({ length: 8 }, () => [])])
    const steps = solveSpider(state)
    expect(steps).toEqual([{ from: { type: 'tableau', pile: 1, index: 0 }, to: { type: 'tableau', pile: 0 } }])
    const final = verifyReplay(
      state,
      steps,
      (s, step) => (step.kind === 'deal' ? spider.dealStock(s) : spider.move(s, step.from, step.to)),
      spider.isWon,
    )
    expect(final?.status).toBe(STATUS.WON)
    expect(final?.completed).toBe(8)
  })

  it('已通关返回空解法;非进行中局面返回 null', () => {
    const won = spiderState(
      Array.from({ length: 10 }, () => []),
      8,
    )
    expect(solveSpider(won)).toEqual([])
    expect(solveSpider({ ...won, status: STATUS.LOST })).toBeNull()
  })
})

describe('空当接龙求解器', () => {
  it('求解并回放到通关', () => {
    const foundations = fullFoundations()
    foundations.C = foundations.C.slice(0, 12)
    const state = freecellState(foundations)
    state.freeCells[0] = card('C', 13)
    const steps = solveFreeCell(state)
    expect(steps).toBeTruthy()
    expect(steps.length).toBeGreaterThan(0)
    const final = verifyReplay(state, steps, (s, step) => freecell.move(s, step.from, step.to), freecell.isWon)
    expect(final?.status).toBe(STATUS.WON)
  })

  it('已通关返回空解法;非进行中局面返回 null', () => {
    const won = freecellState(fullFoundations())
    expect(solveFreeCell(won)).toEqual([])
    expect(solveFreeCell({ ...won, status: STATUS.WON })).toBeNull()
    expect(solveFreeCell(null)).toBeNull()
  })
})
