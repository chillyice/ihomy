// 自由纸牌(FreeCell)通关解法求解器:把当前局面搜成一条能收满四堆的完整走法序列。
// 内部用紧凑状态(id = 花色序号 * 13 + rank - 1),走法仍按页面口径返回 {from,to}。
// 最优优先搜索:访问集合去重 + 安全自动收牌 + 启发式评估,超节点/超时上限返回 null。

import { SUITS } from './solitaire'

const COLUMNS = 8
const FREE_CELLS = 4

const suitOf = (value) => Math.floor(value / 13)
const rankOf = (value) => (value % 13) + 1
const isRed = (value) => {
  const suit = suitOf(value)
  return suit === 1 || suit === 2
}

const cardValue = (card) => SUITS.indexOf(card.suit) * 13 + card.rank - 1

const toCompact = (state) => ({
  cols: state.tableau.map((pile) => pile.map(cardValue)),
  free: state.freeCells.map((card) => (card ? cardValue(card) : -1)),
  found: SUITS.map((suit) => state.foundations[suit].length),
})

const cloneCompact = (state) => ({
  cols: state.cols.map((col) => col.slice()),
  free: state.free.slice(),
  found: state.found.slice(),
})

const isWon = (state) => state.found.every((n) => n === 13)

const stateKey = (state) => {
  const cols = state.cols
    .map((col) => col.join(','))
    .sort()
    .join('|')
  const free = state.free
    .filter((value) => value >= 0)
    .sort((a, b) => a - b)
    .join(',')
  return `${cols}#${free}#${state.found.join(',')}`
}

const canStack = (top, card) => rankOf(top) === rankOf(card) + 1 && isRed(top) !== isRed(card)

/** 安全自动收牌:只有对面两门花色的低一级牌都已收走时才自动收,避免妨碍日常叠牌 */
const safeToFoundation = (value, found) => {
  const rank = rankOf(value)
  if (rank <= 2) return true
  const oppSuits = isRed(value) ? [0, 3] : [1, 2]
  return oppSuits.every((suit) => found[suit] >= rank - 1)
}

const foundationMove = (value) => ({ type: 'foundation', suit: SUITS[suitOf(value)] })

/** 反复把自由格/列顶能安全收走的牌送进花色堆(原地修改传入的新状态) */
function autoCollect(state, steps) {
  for (;;) {
    let moved = false
    for (let cell = 0; cell < FREE_CELLS; cell++) {
      const value = state.free[cell]
      if (value < 0) continue
      const suit = suitOf(value)
      if (rankOf(value) !== state.found[suit] + 1 || !safeToFoundation(value, state.found)) continue
      state.free[cell] = -1
      state.found[suit] += 1
      steps.push({ from: { type: 'free', cell }, to: foundationMove(value) })
      moved = true
      break
    }
    if (moved) continue
    for (let pile = 0; pile < COLUMNS; pile++) {
      const col = state.cols[pile]
      if (!col.length) continue
      const value = col[col.length - 1]
      const suit = suitOf(value)
      if (rankOf(value) !== state.found[suit] + 1 || !safeToFoundation(value, state.found)) continue
      col.pop()
      state.found[suit] += 1
      steps.push({ from: { type: 'tableau', pile, index: col.length }, to: foundationMove(value) })
      moved = true
      break
    }
    if (!moved) return
  }
}

const emptyCellCount = (state) => state.free.filter((value) => value < 0).length
const emptyColumnCount = (state) => state.cols.filter((col) => !col.length).length

const maxMoveCount = (state, toEmptyColumn) => {
  const free = emptyCellCount(state)
  let empty = emptyColumnCount(state)
  if (toEmptyColumn) empty = Math.max(0, empty - 1)
  return (free + 1) * 2 ** empty
}

/** 当前局面所有合法走法(不含从花色堆回撤),带启发式排序分 */
function generateMoves(state) {
  const moves = []
  const freeCell = state.free.indexOf(-1)
  const freeEmpty = emptyCellCount(state)
  const emptyCols = emptyColumnCount(state)
  const firstEmptyColumn = state.cols.findIndex((col) => !col.length)
  const baseMax = (freeEmpty + 1) * 2 ** emptyCols

  const pushMove = (score, from, to) => moves.push({ score, from, to })

  for (let pile = 0; pile < COLUMNS; pile++) {
    const col = state.cols[pile]
    if (!col.length) continue
    // 从列尾找最长的合法降序段,段内任一后缀都可整体搬运
    let start = col.length - 1
    while (start > 0 && canStack(col[start - 1], col[start])) start--
    for (let index = Math.max(start, col.length - baseMax); index < col.length; index++) {
      const length = col.length - index
      const head = col[index]
      const from = { type: 'tableau', pile, index }
      if (length === 1) {
        if (rankOf(head) === state.found[suitOf(head)] + 1) pushMove(1000, from, foundationMove(head))
        if (freeCell >= 0) pushMove(10, from, { type: 'free', cell: freeCell })
      }
      if (length <= baseMax) {
        for (let to = 0; to < COLUMNS; to++) {
          if (to === pile) continue
          const target = state.cols[to]
          if (!target.length) continue
          if (!canStack(target[target.length - 1], head)) continue
          pushMove(160 - Math.min(length, 10), from, { type: 'tableau', pile: to })
        }
      }
      if (firstEmptyColumn >= 0 && firstEmptyColumn !== pile && index > 0 && length <= maxMoveCount(state, true)) {
        pushMove(50, from, { type: 'tableau', pile: firstEmptyColumn })
      }
    }
  }

  for (let cell = 0; cell < FREE_CELLS; cell++) {
    const value = state.free[cell]
    if (value < 0) continue
    const from = { type: 'free', cell }
    if (rankOf(value) === state.found[suitOf(value)] + 1) pushMove(1000, from, foundationMove(value))
    for (let to = 0; to < COLUMNS; to++) {
      const target = state.cols[to]
      if (!target.length) continue
      if (!canStack(target[target.length - 1], value)) continue
      pushMove(220, from, { type: 'tableau', pile: to })
    }
    if (firstEmptyColumn >= 0) pushMove(60, from, { type: 'tableau', pile: firstEmptyColumn })
  }

  moves.sort((a, b) => b.score - a.score)
  return moves
}

function applyMove(state, move) {
  const next = cloneCompact(state)
  const from = move.from
  const to = move.to
  let cards
  if (from.type === 'tableau') {
    cards = next.cols[from.pile].splice(from.index)
  } else if (from.type === 'free') {
    cards = [next.free[from.cell]]
    next.free[from.cell] = -1
  } else {
    return null
  }
  if (!cards.length) return null
  if (to.type === 'foundation') {
    if (cards.length !== 1) return null
    const suit = suitOf(cards[0])
    if (to.suit !== SUITS[suit] || rankOf(cards[0]) !== next.found[suit] + 1) return null
    next.found[suit] += 1
  } else if (to.type === 'free') {
    if (cards.length !== 1 || next.free[to.cell] >= 0) return null
    next.free[to.cell] = cards[0]
  } else if (to.type === 'tableau') {
    const target = next.cols[to.pile]
    if (target.length && !canStack(target[target.length - 1], cards[0])) return null
    if (!target.length && from.type === 'tableau' && cards.length === state.cols[from.pile].length) return null
    if (cards.length > maxMoveCount(state, !target.length)) return null
    target.push(...cards)
  } else {
    return null
  }
  return next
}

class MaxHeap {
  constructor() {
    this.items = []
  }

  get size() {
    return this.items.length
  }

  push(item) {
    const items = this.items
    items.push(item)
    let i = items.length - 1
    while (i > 0) {
      const parent = (i - 1) >> 1
      if (items[parent].priority >= items[i].priority) break
      const tmp = items[parent]
      items[parent] = items[i]
      items[i] = tmp
      i = parent
    }
  }

  pop() {
    const items = this.items
    const top = items[0]
    const last = items.pop()
    if (items.length && last) {
      items[0] = last
      let i = 0
      for (;;) {
        const left = i * 2 + 1
        const right = left + 1
        let best = i
        if (left < items.length && items[left].priority > items[best].priority) best = left
        if (right < items.length && items[right].priority > items[best].priority) best = right
        if (best === i) break
        const tmp = items[best]
        items[best] = items[i]
        items[i] = tmp
        i = best
      }
    }
    return top
  }
}

/** 局面进度评估:已收进花色堆的牌优先,其次是叠好的红黑序列与空自由格/空列 */
function evaluate(state) {
  let found = 0
  for (const n of state.found) found += n
  let links = 0
  for (const col of state.cols) {
    for (let i = 1; i < col.length; i++) {
      if (canStack(col[i - 1], col[i])) links++
    }
  }
  const emptyCells = state.free.filter((value) => value < 0).length
  const emptyCols = state.cols.filter((col) => !col.length).length
  return found * 1000 + links * 18 + emptyCells * 45 + emptyCols * 75
}

function reconstruct(node) {
  const chunks = []
  for (let cur = node; cur && cur.steps; cur = cur.prev) chunks.push(cur.steps)
  chunks.reverse()
  const out = []
  for (const chunk of chunks) for (const step of chunk) out.push(step)
  return out
}

/**
 * 求解当前自由纸牌局面,返回从当前局面到通关的走法数组 [{from,to}...]。
 * 局面本来已通关返回 [];在节点数/时间上限内找不到解法返回 null。
 */
export function solveFreeCell(state, { maxNodes = 120000, timeLimitMs = 1600, depthPenalty = 2 } = {}) {
  if (!state || state.status !== 'PLAYING') return null
  const start = toCompact(state)
  if (isWon(start)) return []

  const rootSteps = []
  autoCollect(start, rootSteps)
  if (isWon(start)) return rootSteps

  const deadline = Date.now() + timeLimitMs
  const visited = new Set([stateKey(start)])
  const heap = new MaxHeap()
  const root = { state: start, prev: null, steps: rootSteps, tie: 0 }
  heap.push({ ...root, priority: evaluate(start) })
  let nodes = 0

  while (heap.size) {
    nodes++
    if (nodes > maxNodes || ((nodes & 63) === 0 && Date.now() > deadline)) return null
    const frame = heap.pop()
    const curState = frame.state
    frame.state = null
    const depth = (frame.tie || 0) + 1
    for (const move of generateMoves(curState)) {
      const applied = applyMove(curState, move)
      if (!applied) continue
      const autoSteps = []
      autoCollect(applied, autoSteps)
      if (isWon(applied)) return reconstruct({ prev: frame, steps: [move, ...autoSteps] })
      const key = stateKey(applied)
      if (visited.has(key)) continue
      visited.add(key)
      const priority = evaluate(applied) - depth * depthPenalty
      heap.push({
        state: applied,
        prev: frame,
        steps: [move, ...autoSteps],
        priority,
        tie: depth,
      })
    }
  }
  return null
}
