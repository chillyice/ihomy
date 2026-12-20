// 每种模式使用自己的种子，同一关重开时复现原布局。
export function randomFromSeed(seed) {
  let state = seed
  return () => {
    state = (state + 0x6d2b79f5) | 0
    let n = Math.imul(state ^ (state >>> 15), state | 1)
    n ^= n + Math.imul(n ^ (n >>> 7), n | 61)
    return ((n ^ (n >>> 14)) >>> 0) / 4294967296
  }
}

// 两种棋盘都按从尾到头的顺序存点。平面箭头取最后一段的方向，
// 立体积木另存方向（单格积木无法靠点序推断）。
export function direction(piece) {
  if (piece.dir) return piece.dir
  const head = piece.points.at(-1),
    previous = piece.points.at(-2)
  return [head[0] - previous[0], head[1] - previous[1]]
}

const rays = new WeakMap()

// 一局中原始坐标不变。预先记录箭头前方所有障碍及其真实距离，
// 查询时仅检查仍在场的编号，跨过空洞或已移出的格子。
function traceRays(board) {
  const size = board.size ?? [board.cols, board.rows]
  const grid = new Map()
  for (const piece of board.pieces) {
    for (const pt of piece.points) grid.set(pt.join(), piece.id)
  }
  return board.pieces.map((piece) => {
    const dir = direction(piece)
    const head = piece.points.at(-1)
    const ray = []
    for (let distance = 1; ; distance++) {
      const pt = head.map((v, i) => v + dir[i] * distance)
      if (pt.some((v, i) => v < 0 || v >= size[i])) break
      const id = grid.get(pt.join())
      if (id !== undefined) ray.push({ id, distance })
    }
    return ray
  })
}

export function blocker(board, alive, id) {
  if (!rays.has(board)) rays.set(board, traceRays(board))
  for (const hit of rays.get(board)[id]) if (alive.has(hit.id)) return hit
  return null
}
