// 蜘蛛纸牌(Spider)通关解法求解器:把当前局面搜成一条能收满八组同花的完整走法序列。
// 内部用紧凑状态(牌值 = 花色序号 * 13 + rank - 1,桌面列用 bit64 标记正面),
// 走法按页面口径返回 {kind:'deal'} 或 {from,to};每步搬运/发牌后的自动收组与引擎同口径。
// 最优优先搜索:按进度评估(收组、露暗牌、暗牌被压层数、同花接续)扩展,访问集合去重,超限返回 null。

import { COLUMNS, COMPLETE_TARGET, SEQUENCE_LEN, SUITS } from './spider'

const FACE_UP = 64
const MASK = 63
const WEIGHTS = { completed: 4000, suit: 14, off: 3, hidden: 70, empty: 4, blocked: 10 }

const suitOf = (value) => Math.floor(value / 13)
const rankOf = (value) => (value % 13) + 1
const isFaceUp = (code) => (code & FACE_UP) !== 0
const codeValue = (code) => code & MASK

const cardValue = (card) => SUITS.indexOf(card.suit) * 13 + card.rank - 1

const toCompact = (state) => ({
  cols: state.tableau.map((pile) => pile.map((card) => cardValue(card) | (card.faceUp ? FACE_UP : 0))),
  stock: state.stock.map(cardValue),
  completed: state.completed,
})

const cloneCompact = (state) => ({
  cols: state.cols.map((col) => col.slice()),
  stock: state.stock.slice(),
  completed: state.completed,
})

const isWon = (state) => state.completed >= COMPLETE_TARGET

const stateKey = (state) => {
  const colKeys = state.cols.map((col) => String.fromCharCode(...col))
  // 牌堆空了以后十列位置不再影响规则,可以排序去重;还有牌堆时列号决定下一排发到哪列
  const cols = state.stock.length ? colKeys.join('|') : colKeys.sort().join('|')
  return `${cols}#${state.stock.length ? String.fromCharCode(...state.stock) : ''}#${state.completed}`
}

const canStackOnTableau = (topCode, value) => {
  if (topCode == null) return true
  if (!isFaceUp(topCode)) return false
  return rankOf(codeValue(topCode)) === rankOf(value) + 1
}

const canDealStock = (state) => state.stock.length >= COLUMNS && state.cols.every((col) => col.length > 0)

/** 收走列尾凑齐的 K→A 同花序列;收走后若露出背面牌立即翻开(与引擎一致) */
function collectCompleted(state) {
  for (const pile of state.cols) {
    if (pile.length < SEQUENCE_LEN) continue
    const start = pile.length - SEQUENCE_LEN
    if (!isFaceUp(pile[start]) || rankOf(codeValue(pile[start])) !== 13) continue
    const suit = suitOf(codeValue(pile[start]))
    let ok = true
    for (let i = 1; i < SEQUENCE_LEN; i++) {
      const code = pile[start + i]
      if (!isFaceUp(code) || suitOf(codeValue(code)) !== suit || rankOf(codeValue(code)) !== SEQUENCE_LEN - i) {
        ok = false
        break
      }
    }
    if (!ok) continue
    pile.splice(start, SEQUENCE_LEN)
    state.completed += 1
    if (pile.length && !isFaceUp(pile[pile.length - 1])) pile[pile.length - 1] |= FACE_UP
  }
}

function applyMove(state, move) {
  if (move.from.pile === move.to.pile) return null
  const source = state.cols[move.from.pile]
  if (move.from.index >= source.length) return null
  const cards = source.slice(move.from.index)
  if (!cards.length) return null
  const nextSource = source.slice(0, move.from.index)
  if (nextSource.length && !isFaceUp(nextSource[nextSource.length - 1])) nextSource[nextSource.length - 1] |= FACE_UP
  const nextTarget = state.cols[move.to.pile].slice()
  for (const card of cards) nextTarget.push(card | FACE_UP)
  const cols = state.cols.slice()
  cols[move.from.pile] = nextSource
  cols[move.to.pile] = nextTarget
  const next = { cols, stock: state.stock, completed: state.completed }
  collectCompleted(next)
  return next
}

function applyDeal(state) {
  if (!canDealStock(state)) return null
  const next = cloneCompact(state)
  for (const col of next.cols) {
    const value = next.stock.pop()
    col.push(value | FACE_UP)
  }
  collectCompleted(next)
  return next
}

const applyStep = (state, step) => (step.kind === 'deal' ? applyDeal(state) : applyMove(state, step))

/** 把 from 列 index 起的后缀搬到 to 列后,是否刚好在 to 列凑成 K→A 同花并收走一组 */
function completesSequence(state, from, index, to) {
  const source = state.cols[from]
  const cards = source.length - index
  if (cards < 1 || cards > SEQUENCE_LEN) return false
  const head = source[index]
  const suit = suitOf(codeValue(head))
  if (cards > 1) {
    for (let i = 1; i < cards; i++) {
      const code = source[index + i]
      if (suitOf(codeValue(code)) !== suit || rankOf(codeValue(code)) !== cards - i) return false
    }
  }
  if (rankOf(codeValue(head)) !== cards) return false
  const target = state.cols[to]
  const need = SEQUENCE_LEN - cards
  if (target.length < need) return false
  const offset = target.length - need
  for (let i = 0; i < need; i++) {
    const code = target[offset + i]
    if (!isFaceUp(code) || suitOf(codeValue(code)) !== suit || rankOf(codeValue(code)) !== SEQUENCE_LEN - i) return false
  }
  return true
}

/** 当前局面所有合法走法(整列搬到空列视为无意义跳过),带启发式排序分 */
function generateMoves(state) {
  const moves = []
  const pushMove = (score, move) => moves.push({ score, move })

  for (let from = 0; from < COLUMNS; from++) {
    const col = state.cols[from]
    if (!col.length) continue
    let start = col.length - 1
    if (!isFaceUp(col[start])) continue
    while (start > 0) {
      const prev = col[start - 1]
      const cur = col[start]
      if (!isFaceUp(prev)) break
      if (suitOf(codeValue(prev)) !== suitOf(codeValue(cur))) break
      if (rankOf(codeValue(prev)) !== rankOf(codeValue(cur)) + 1) break
      start--
    }
    for (let index = start; index < col.length; index++) {
      const head = codeValue(col[index])
      const length = col.length - index
      const revealsHidden = index > 0 && !isFaceUp(col[index - 1])
      const breaksRun = index > start && isFaceUp(col[index - 1]) && suitOf(codeValue(col[index - 1])) === suitOf(head)
      for (let to = 0; to < COLUMNS; to++) {
        if (to === from) continue
        const target = state.cols[to]
        const top = target.length ? target[target.length - 1] : null
        if (!canStackOnTableau(top, head)) continue
        if (!top && index === 0) continue
        const completes = completesSequence(state, from, index, to)
        const extendsSuit = !!top && suitOf(codeValue(top)) === suitOf(head)
        // 只保留有明确进展的走法:翻暗牌、同花接续、凑一整组、腾空一列或挪到空列
        const emptiesColumn = index === 0
        if (!revealsHidden && !extendsSuit && !completes && !emptiesColumn && top) continue
        let score = length
        if (index > 0) score += 5
        if (revealsHidden) score += 100
        else if (index > 0 && !isFaceUp(col[index - 1])) score += 20
        if (top) {
          if (suitOf(codeValue(top)) === suitOf(head)) score += 55
          else score += 10
        } else {
          score += 20
        }
        if (breaksRun) score -= 30
        if (completes) score += 2000
        if (index === 0) score -= 5
        pushMove(score, {
          from: { type: 'tableau', pile: from, index },
          to: { type: 'tableau', pile: to },
        })
      }
    }
  }
  if (canDealStock(state)) pushMove(5, { kind: 'deal' })
  moves.sort((a, b) => b.score - a.score)
  return moves.map((item) => item.move)
}

/** 局面进度评估:已完成组优先,其次露出的暗牌、暗牌被压层数、同花接续与空列 */
function evaluate(state) {
  let hidden = 0
  let blocked = 0
  let emptyCols = 0
  let nonSuitLinks = 0
  const suitLinks = [0, 0, 0, 0]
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
      if (i === 0) continue
      const prev = col[i - 1]
      if (!isFaceUp(prev) || rankOf(codeValue(prev)) !== rankOf(codeValue(code)) + 1) continue
      if (suitOf(codeValue(prev)) === suitOf(codeValue(code))) suitLinks[suitOf(codeValue(code))]++
      else nonSuitLinks++
    }
  }
  let linkScore = 0
  for (const n of suitLinks) linkScore += n * WEIGHTS.suit
  return (
    state.completed * WEIGHTS.completed +
    linkScore +
    nonSuitLinks * WEIGHTS.off -
    hidden * WEIGHTS.hidden -
    blocked * WEIGHTS.blocked +
    emptyCols * WEIGHTS.empty
  )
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

function reconstruct(node) {
  const steps = []
  for (let cur = node; cur && cur.move; cur = cur.prev) steps.push(cur.move)
  steps.reverse()
  return steps
}

/**
 * 求解当前蜘蛛纸牌局面,返回从当前局面到通关的走法数组([{kind:'deal'} | {from,to}...])。
 * 局面本来已通关返回 [];在节点数/时间上限内找不到解法返回 null。
 */
export function solveSpider(state, { maxNodes = 120000, timeLimitMs = 1600 } = {}) {
  if (!state || state.status !== 'PLAYING') return null
  const start = toCompact(state)
  if (isWon(start)) return []

  const deadline = Date.now() + timeLimitMs
  const visited = new Set([stateKey(start)])
  const heap = new MaxHeap()
  heap.push({
    state: start,
    prev: null,
    move: null,
    priority: evaluate(start),
    tie: 0,
  })
  let nodes = 0

  while (heap.size) {
    nodes++
    if (nodes > maxNodes || ((nodes & 63) === 0 && Date.now() > deadline)) return null
    const frame = heap.pop()
    const curState = frame.state
    const moves = generateMoves(curState)
    frame.state = null
    const depth = (frame.tie || 0) + 1
    for (const move of moves) {
      const applied = applyStep(curState, move)
      if (!applied) continue
      if (isWon(applied)) return reconstruct({ prev: frame, move })
      const key = stateKey(applied)
      if (visited.has(key)) continue
      visited.add(key)
      heap.push({
        state: applied,
        prev: frame,
        move,
        priority: evaluate(applied) - depth * 5,
        tie: depth,
      })
    }
  }
  return null
}
