import { PIECES } from './huarong'

// 拖动量以格为单位。只沿主轴跟手，抵住障碍物时不能把棋子拖进邻格。
export function dragOffset(moves, dx, dy) {
  const horizontal = Math.abs(dx) >= Math.abs(dy)
  const amount = horizontal ? dx : dy
  const legal = moves.map((m) => (horizontal ? m.dx : m.dy))
  const value = Math.max(Math.min(0, ...legal), Math.min(Math.max(0, ...legal), amount))
  return { dx: horizontal ? value : 0, dy: horizontal ? 0 : value }
}

export function snapMove(piece, { dx, dy }) {
  // 允许短划；跨两格时在一格半处切换，正反方向对称。
  const snap = (n) => (Math.abs(n) < 0.26 ? 0 : Math.sign(n) * Math.max(1, Math.round(Math.abs(n))))
  return { piece, dx: snap(dx), dy: snap(dy) }
}

// 箭头只覆盖滑动方向最远的空格。长条横移与竖移需要不同的点击范围。
export function targetPosition(board, { piece, dx, dy }) {
  const { w, h } = PIECES[piece]
  const x = (board[piece] % 4) + dx + (dx > 0 ? w - 1 : 0)
  const y = Math.floor(board[piece] / 4) + dy + (dy > 0 ? h - 1 : 0)
  return { left: x * 25 + '%', top: y * 20 + '%', width: (dx ? 1 : w) * 25 + '%', height: (dy ? 1 : h) * 20 + '%' }
}

export function direction({ dx, dy }) {
  if (dx) return dx < 0 ? 'left' : 'right'
  return dy < 0 ? 'up' : 'down'
}
