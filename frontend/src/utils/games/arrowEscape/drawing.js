// 两种棋盘以及消除粒子使用同一套颜色和绘制工具。
export const colors = ['#318bff', '#ff5957', '#18c992', '#9061fa', '#ffa71d', '#14bce2', '#fc62a2']
export const limit = (v, min = 0, max = 1) => Math.max(min, Math.min(v, max))
export const mix = (a, b, t) => a + (b - a) * t
export function tint(s, f) {
  const n = parseInt(s.slice(1), 16),
    m = f > 0 ? 255 : 0
  return (
    '#' +
    [16, 8, 0]
      .map((k) =>
        Math.round(mix((n >> k) & 255, m, Math.abs(f)))
          .toString(16)
          .padStart(2, '0'),
      )
      .join('')
  )
}
export function paint(c, x1, y1, x2, y2, stops) {
  const g = c.createLinearGradient(x1, y1, x2, y2)
  stops.forEach((s, i) => g.addColorStop(i / (stops.length - 1), s))
  return g
}
export function disk(c, x, y, r, color) {
  c.beginPath()
  c.arc(x, y, r, 0, Math.PI * 2)
  c.fillStyle = color
  c.fill()
}
export function star(c, x, y, r, color) {
  c.beginPath()
  c.moveTo(x, y - r)
  c.quadraticCurveTo(x + 0.12 * r, y - 0.12 * r, x + r, y)
  c.quadraticCurveTo(x + 0.12 * r, y + 0.12 * r, x, y + r)
  c.quadraticCurveTo(x - 0.12 * r, y + 0.12 * r, x - r, y)
  c.quadraticCurveTo(x - 0.12 * r, y - 0.12 * r, x, y - r)
  c.fillStyle = color
  c.fill()
}
// 邻接同色的代价最高，其次平衡全局的颜色使用次数。
export function colorBoard(board, level) {
  const cells = new Map(),
    painted = [],
    counts = colors.map(() => 0)
  for (const p of board.pieces) {
    const costs = counts.map((n, k) => n * 0.18 + ((p.id * 31 + k * 11 + level * 3) % 17) * 0.055)
    for (const pt of p.points) {
      for (let d = 0; d < pt.length; d++) {
        for (const v of [-1, 1]) {
          const other = pt.slice()
          other[d] += v
          const index = cells.get(other.join())
          if (index !== undefined) costs[index] += 3
        }
      }
    }
    const chosen = costs.indexOf(Math.min(...costs))
    counts[chosen]++
    painted.push(colors[chosen])
    for (const pt of p.points) cells.set(pt.join(), chosen)
  }
  return painted
}
