export function isShifted(row, topShifted) {
  return (row % 2 === 1) !== topShifted
}

export function neighbors(row, col, topShifted, cols) {
  const other = col + (isShifted(row, topShifted) ? 1 : -1)
  return [
    [row, col - 1],
    [row, col + 1],
    [row - 1, col],
    [row - 1, other],
    [row + 1, col],
    [row + 1, other],
  ].filter(([r, c]) => r >= 0 && c >= 0 && c < cols)
}

// 以逻辑像素和秒计算位移，不依赖屏幕刷新率。
export function fallDistance(elapsedMs) {
  const seconds = Math.max(0, elapsedMs) / 1000
  return 0.5 * 4200 * seconds ** 2
}

export function pushOffset(elapsedMs, height) {
  const t = Math.max(0, Math.min(1, elapsedMs / 200))
  return height * (t * t * (3 - 2 * t) - 1)
}
