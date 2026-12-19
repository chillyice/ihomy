// 棋盘用各棋子左上角的格号表示，按行从 0 数到 19。棋子顺序固定，方便存档和回放。
const WIDTH = 4
const HEIGHT = 5
const CELLS = WIDTH * HEIGHT
const EXIT = 13
const DIRECTIONS = [
  [0, -1],
  [0, 1],
  [-1, 0],
  [1, 0],
]

export const PIECES = [
  { id: 'cao', w: 2, h: 2 },
  { id: 'guan', w: 2, h: 1 },
  { id: 'zhang', w: 1, h: 2 },
  { id: 'zhao', w: 1, h: 2 },
  { id: 'ma', w: 1, h: 2 },
  { id: 'huang', w: 1, h: 2 },
  { id: 'bing1', w: 1, h: 1 },
  { id: 'bing2', w: 1, h: 1 },
  { id: 'bing3', w: 1, h: 1 },
  { id: 'bing4', w: 1, h: 1 },
]

// 同一枚棋子沿直线滑动任意格计一步。每关的 par 都通过最短路回放验证。
export const LEVELS = [
  { id: 1, board: [9, 5, 4, 7, 12, 15, 0, 1, 2, 18], par: 4 },
  { id: 2, board: [14, 9, 1, 3, 12, 13, 0, 4, 8, 11], par: 7 },
  { id: 3, board: [8, 14, 0, 1, 6, 7, 2, 3, 16, 19], par: 12 },
  { id: 4, board: [9, 17, 0, 1, 2, 3, 8, 11, 12, 15], par: 17 },
  { id: 5, board: [5, 17, 4, 7, 12, 15, 1, 2, 13, 14], par: 31 },
  { id: 6, board: [4, 18, 10, 11, 12, 13, 0, 1, 2, 3], par: 47 },
  { id: 7, board: [1, 17, 8, 9, 10, 11, 0, 3, 4, 7], par: 61 },
  { id: 8, board: [5, 13, 4, 7, 12, 15, 0, 3, 17, 18], par: 73 },
  { id: 9, board: [1, 9, 0, 3, 8, 11, 13, 14, 16, 19], par: 90 },
]

// 每个落点对应 20 位占用图，越界落点为 0。
const masks = PIECES.map(({ w, h }) => {
  const row = (1 << w) - 1
  const shape = h === 2 ? row | (row << WIDTH) : row
  return Array.from({ length: CELLS }, (_, pos) => ((pos % WIDTH) + w <= WIDTH && pos + (h - 1) * WIDTH < CELLS ? shape << pos : 0))
})

function occupancy(board) {
  if (!Array.isArray(board) || board.length !== PIECES.length) return 0
  let occupied = 0
  for (let i = 0; i < board.length; i++) {
    const pos = board[i]
    if (!Number.isInteger(pos)) return 0
    const mask = masks[i][pos]
    if (!mask || occupied & mask) return 0
    occupied |= mask
  }
  return occupied
}

export function isValidBoard(board) {
  return occupancy(board) !== 0
}

export function isSolved(board) {
  return board?.[0] === EXIT && isValidBoard(board)
}

export function getMoves(board, piece) {
  const moves = []
  const occupied = occupancy(board)
  if (!occupied || board[0] === EXIT) return moves
  for (let i = 0; i < board.length; i++) {
    if (piece !== undefined && piece !== i) continue
    const pos = board[i]
    const blockers = occupied ^ masks[i][pos]
    for (const [x, y] of DIRECTIONS) {
      // 逐格试探，横移不能绕到相邻行，也不能越过其他棋子。
      for (let steps = 1; ; steps++) {
        const dx = x * steps
        const dy = y * steps
        const col = (pos % WIDTH) + dx
        if (col < 0 || col >= WIDTH) break
        const mask = masks[i][pos + dx + dy * WIDTH]
        if (!mask || mask & blockers) break
        moves.push({ piece: i, dx, dy })
      }
    }
  }
  return moves
}

function applyMove(board, { piece, dx, dy }) {
  const next = board.slice()
  next[piece] += dx + dy * WIDTH
  return next
}

export function movePiece(board, move) {
  if (!move || !Number.isInteger(move.piece)) return null
  const legal = getMoves(board, move.piece).some(({ dx, dy }) => dx === move.dx && dy === move.dy)
  return legal ? applyMove(board, move) : null
}

// 同形棋子互换不影响解法。只在判重时合并，实际路径仍保留各棋子的身份。
// 曹操、关羽的格号共不到 9 位，再拼上两组 20 位左上角图，整数可精确表示。
function positionKey(board) {
  let generals = 0
  let soldiers = 0
  for (let i = 2; i < 6; i++) generals |= 1 << board[i]
  for (let i = 6; i < board.length; i++) soldiers |= 1 << board[i]
  const scale = 2 ** CELLS
  return ((board[0] * CELLS + board[1]) * scale + generals) * scale + soldiers
}

export function solve(board) {
  if (!isValidBoard(board)) return null
  const queue = [{ board }]
  const seen = new Set([positionKey(board)])
  for (const node of queue) {
    if (node.board[0] === EXIT) {
      const path = []
      for (let step = node; step.parent; step = step.parent) path.push(step.move)
      return path.reverse()
    }
    for (const move of getMoves(node.board)) {
      const next = applyMove(node.board, move)
      const key = positionKey(next)
      if (seen.has(key)) continue
      seen.add(key)
      queue.push({ board: next, parent: node, move })
    }
  }
  return null
}
