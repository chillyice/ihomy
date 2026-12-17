// 纸牌接龙(Klondike)通关解法求解器:把当前局面搜成一条能收满四花色堆的完整走法序列。
// 内部用紧凑状态(牌值 = 花色序号 * 13 + rank - 1,桌面列用 bit64 标记正面),
// 走法按页面口径返回 {kind:'draw'} 或 {from,to}。
// 最优优先搜索(超时后深度优先兜底):访问集合去重(桌面列视为无序) + 自动收牌 + 启发式评估,超节点/超时上限返回 null。

import { SUITS, TABLEAU_PILES } from './solitaire'

const FACE_UP = 64
const MASK = 63

const suitOf = (value) => Math.floor(value / 13)
const rankOf = (value) => (value % 13) + 1
const isRed = (value) => {
  const suit = suitOf(value)
  return suit === 1 || suit === 2
}
const isFaceUp = (code) => (code & FACE_UP) !== 0
const codeValue = (code) => code & MASK

const cardValue = (card) => SUITS.indexOf(card.suit) * 13 + card.rank - 1

const toCompact = (state) => ({
  stock: state.stock.map(cardValue),
  waste: state.waste.map(cardValue),
  cols: state.tableau.map((pile) => pile.map((card) => cardValue(card) | (card.faceUp ? FACE_UP : 0))),
  found: SUITS.map((suit) => state.foundations[suit].length),
  drawCount: state.drawCount === 3 ? 3 : 1,
})

const cloneCompact = (state) => ({
  stock: state.stock.slice(),
  waste: state.waste.slice(),
  cols: state.cols.map((col) => col.slice()),
  found: state.found.slice(),
  drawCount: state.drawCount,
})

const isWon = (state) => state.found.every((n) => n === 13)

const stateKey = (state) => {
  const cols = state.cols
    .map((col) => col.join(','))
    .sort()
    .join('|')
  return `${cols}#${state.waste.join(',')}#${state.stock.join(',')}#${state.found.join(',')}`
}

const canStackOnTableau = (topCode, value) => {
  if (topCode == null) return rankOf(value) === 13
  if (!isFaceUp(topCode)) return false
  const topValue = codeValue(topCode)
  return rankOf(topValue) === rankOf(value) + 1 && isRed(topValue) !== isRed(value)
}

const foundationMove = (value) => ({ type: 'foundation', suit: SUITS[suitOf(value)] })

/** 反复把废牌堆顶/桌面列顶能收的牌送进花色堆(接龙收牌永不阻塞,可放心自动收;原地修改传入的新状态) */
function autoCollect(state, steps) {
  for (;;) {
    let moved = false
    if (state.waste.length) {
      const value = state.waste[state.waste.length - 1]
      const suit = suitOf(value)
      if (rankOf(value) === state.found[suit] + 1) {
        state.waste.pop()
        state.found[suit] += 1
        steps.push({ from: { type: 'waste' }, to: foundationMove(value) })
        moved = true
      }
    }
    if (!moved) {
      for (let pile = 0; pile < TABLEAU_PILES; pile++) {
        const col = state.cols[pile]
        if (!col.length) continue
        const top = col[col.length - 1]
        if (!isFaceUp(top)) continue
        const value = codeValue(top)
        const suit = suitOf(value)
        if (rankOf(value) !== state.found[suit] + 1) continue
        const index = col.length - 1
        col.pop()
        if (col.length && !isFaceUp(col[col.length - 1])) col[col.length - 1] |= FACE_UP
        state.found[suit] += 1
        steps.push({ from: { type: 'tableau', pile, index }, to: foundationMove(value) })
        moved = true
        break
      }
    }
    if (!moved) return
  }
}

/** 当前局面所有合法走法(不含从花色堆回撤),带启发式排序分 */
function generateMoves(state) {
  const moves = []
  const pushMove = (score, move) => moves.push({ score, move })
  const firstEmptyCol = state.cols.findIndex((col) => !col.length)

  if (state.stock.length || state.waste.length) pushMove(5, { kind: 'draw' })

  if (state.waste.length) {
    const value = state.waste[state.waste.length - 1]
    const suit = suitOf(value)
    if (rankOf(value) === state.found[suit] + 1) {
      pushMove(1000, { from: { type: 'waste' }, to: { type: 'foundation', suit: SUITS[suit] } })
    }
    for (let pile = 0; pile < TABLEAU_PILES; pile++) {
      const col = state.cols[pile]
      const top = col.length ? col[col.length - 1] : null
      if (!canStackOnTableau(top, value)) continue
      if (!top && pile !== firstEmptyCol) continue
      pushMove(top ? 95 : 70, { from: { type: 'waste' }, to: { type: 'tableau', pile } })
    }
  }

  for (let pile = 0; pile < TABLEAU_PILES; pile++) {
    const col = state.cols[pile]
    if (!col.length) continue
    // 找到可整体搬运的正面降序段起点,段内任一后缀都可搬运
    let start = col.length - 1
    if (!isFaceUp(col[start])) continue
    while (start > 0 && isFaceUp(col[start - 1]) && canStackOnTableau(col[start - 1], codeValue(col[start]))) start--
    for (let index = start; index < col.length; index++) {
      const head = codeValue(col[index])
      const length = col.length - index
      const from = { type: 'tableau', pile, index }
      const suit = suitOf(head)
      if (length === 1 && rankOf(head) === state.found[suit] + 1) {
        pushMove(1000, { from, to: { type: 'foundation', suit: SUITS[suit] } })
      }
      const revealsHidden = index > 0 && !isFaceUp(col[index - 1])
      for (let to = 0; to < TABLEAU_PILES; to++) {
        if (to === pile) continue
        const target = state.cols[to]
        const top = target.length ? target[target.length - 1] : null
        if (!canStackOnTableau(top, head)) continue
        if (!top) {
          if (index === 0 || to !== firstEmptyCol) continue
        }
        let score = index === start ? 80 : 55
        if (revealsHidden) score += 40
        if (!top) score -= 10
        if (length > 1) score += Math.min(length, 6)
        pushMove(score, { from, to: { type: 'tableau', pile: to } })
      }
    }
  }

  moves.sort((a, b) => b.score - a.score)
  return moves.map((item) => item.move)
}

function applyDraw(state) {
  const next = cloneCompact(state)
  if (next.stock.length) {
    const count = Math.min(next.drawCount, next.stock.length)
    for (let i = 0; i < count; i++) next.waste.push(next.stock.pop())
  } else if (next.waste.length) {
    while (next.waste.length) next.stock.push(next.waste.pop())
  } else {
    return null
  }
  return next
}

function applyMove(state, move) {
  const next = cloneCompact(state)
  let value
  if (move.from.type === 'waste') {
    value = next.waste.pop()
  } else if (move.from.type === 'tableau') {
    const col = next.cols[move.from.pile]
    const cards = col.splice(move.from.index)
    if (!cards.length) return null
    value = codeValue(cards[0])
    if (col.length && !isFaceUp(col[col.length - 1])) col[col.length - 1] |= FACE_UP
    if (move.to.type === 'tableau') {
      for (const card of cards) next.cols[move.to.pile].push(card | FACE_UP)
      return next
    }
    if (cards.length !== 1) return null
  } else {
    return null
  }
  if (value == null) return null
  if (move.to.type === 'foundation') {
    const suit = suitOf(value)
    if (move.to.suit !== SUITS[suit] || rankOf(value) !== next.found[suit] + 1) return null
    next.found[suit] += 1
    return next
  }
  if (move.to.type === 'tableau') {
    const target = next.cols[move.to.pile]
    if (target.length && !canStackOnTableau(target[target.length - 1], value)) return null
    target.push(value | FACE_UP)
    return next
  }
  return null
}

const applyStep = (state, step) => (step.kind === 'draw' ? applyDraw(state) : applyMove(state, step))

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

/** 局面进度评估:花色堆进度优先,其次是翻出的暗牌与桌面列已排好的序列 */
function evaluate(state) {
  let found = 0
  for (const n of state.found) found += n
  let hidden = 0
  let blocked = 0
  let links = 0
  let emptyCols = 0
  for (const col of state.cols) {
    if (!col.length) {
      emptyCols++
      continue
    }
    let hiddenBelow = 0
    for (let i = 0; i < col.length; i++) {
      const code = col[i]
      if (!isFaceUp(code)) {
        hidden++
        hiddenBelow++
        continue
      }
      blocked += hiddenBelow
      if (i > 0 && isFaceUp(col[i - 1]) && canStackOnTableau(col[i - 1], codeValue(code))) links++
    }
  }
  return found * 1000 + links * 10 + emptyCols * 35 - hidden * 70 - blocked * 10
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
 * 求解当前接龙局面,返回从当前局面到通关的走法数组([{kind:'draw'} | {from,to}...])。
 * 局面本来已通关返回 [];在节点数/时间上限内找不到解法返回 null。
 */
function solveKlondikeBestFirst(state, { maxNodes = 120000, timeLimitMs = 1000, depthPenalty = 5 } = {}) {
  if (!state || state.status !== 'PLAYING') return null
  const start = toCompact(state)
  if (isWon(start)) return []

  const rootSteps = []
  autoCollect(start, rootSteps)
  if (isWon(start)) return rootSteps

  const deadline = Date.now() + timeLimitMs
  const visited = new Set([stateKey(start)])
  const heap = new MaxHeap()
  heap.push({
    state: start,
    prev: null,
    steps: rootSteps,
    priority: evaluate(start),
    tie: 0,
  })
  let nodes = 0

  while (heap.size) {
    nodes++
    if (nodes > maxNodes || ((nodes & 63) === 0 && Date.now() > deadline)) return null
    const frame = heap.pop()
    const curState = frame.state
    frame.state = null
    const depth = (frame.tie || 0) + 1
    for (const move of generateMoves(curState)) {
      const applied = applyStep(curState, move)
      if (!applied) continue
      const autoSteps = []
      autoCollect(applied, autoSteps)
      if (isWon(applied)) return reconstruct({ prev: frame, steps: [move, ...autoSteps] })
      const key = stateKey(applied)
      if (visited.has(key)) continue
      visited.add(key)
      heap.push({
        state: applied,
        prev: frame,
        steps: [move, ...autoSteps],
        priority: evaluate(applied) - depth * depthPenalty,
        tie: depth,
      })
    }
  }
  return null
}

/** 深度优先兜底:优先队列在部分牌局上会卡在平台,换深度优先搜索重试 */
function solveKlondikeDFS(state, { maxNodes = 120000, timeLimitMs = 800 } = {}) {
  if (!state || state.status !== 'PLAYING') return null
  const start = toCompact(state)
  if (isWon(start)) return []

  const rootSteps = []
  autoCollect(start, rootSteps)
  if (isWon(start)) return rootSteps

  const deadline = Date.now() + timeLimitMs
  const visited = new Set([stateKey(start)])
  const stack = [
    {
      state: start,
      moves: generateMoves(start),
      index: 0,
      link: { steps: rootSteps, prev: null },
    },
  ]
  let nodes = 0

  while (stack.length) {
    nodes++
    if (nodes > maxNodes || ((nodes & 255) === 0 && Date.now() > deadline)) return null
    const frame = stack[stack.length - 1]
    if (frame.index >= frame.moves.length) {
      stack.pop()
      continue
    }
    const move = frame.moves[frame.index++]
    const applied = applyStep(frame.state, move)
    if (!applied) continue
    const autoSteps = []
    autoCollect(applied, autoSteps)
    if (isWon(applied)) return reconstruct({ prev: frame.link, steps: [move, ...autoSteps] })
    const key = stateKey(applied)
    if (visited.has(key)) continue
    visited.add(key)
    stack.push({
      state: applied,
      moves: generateMoves(applied),
      index: 0,
      link: { steps: [move, ...autoSteps], prev: frame.link },
    })
  }
  return null
}

/**
 * 求解当前接龙局面,返回从当前局面到通关的走法数组([{kind:'draw'} | {from,to}...])。
 * 先用最优优先搜索,超时后用深度优先搜索兜底;局面本来已通关返回 [],找不到解法返回 null。
 */
export function solveKlondike(state, { maxNodes = 120000, timeLimitMs = 1800, depthPenalty = 5 } = {}) {
  const bestFirstBudget = Math.floor(timeLimitMs * 0.55)
  const first = solveKlondikeBestFirst(state, {
    maxNodes: Math.ceil(maxNodes * 0.6),
    timeLimitMs: bestFirstBudget,
    depthPenalty,
  })
  if (first !== null) return first
  if (!state || state.status !== 'PLAYING') return null
  return solveKlondikeDFS(state, {
    maxNodes,
    timeLimitMs: Math.max(200, timeLimitMs - bestFirstBudget),
  })
}
