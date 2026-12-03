// 桌宠只沿一条侧边留白竖直活动。这里只留几何与时间常量,组件负责渲染和调度。
export const PET_SPEED = 46 // px/s:慢慢晃过去,别把视线抢走
export const PET_MIN_WALK = 44 // 可走空间不足这个距离就原地待着
const PET_WALK_MIN = 72
const PET_WALK_MAX = 190

// 可见颜料(含头顶水花与尾巴)比整块方形画幅小一圈,避让与落点按这个半径算。
export function petBodyRadius(size) {
  return Math.max(12, size * 0.46)
}

// 同一 x 处、当前 y 上下最近的障碍决定还能走多远。
export function petSpan(y, x, radius, lane, obstacles) {
  let top = lane.top + radius + 4
  let bottom = lane.bottom - radius - 4
  for (const rect of obstacles) {
    if (x + radius <= rect.left || x - radius >= rect.right) continue
    if (rect.bottom <= y) top = Math.max(top, rect.bottom + radius + 2)
    else if (rect.top >= y) bottom = Math.min(bottom, rect.top - radius - 2)
  }
  return { top, bottom }
}

export function petFits(seat, lanes, obstacles) {
  const radius = petBodyRadius(seat.size)
  const box = {
    left: seat.x - radius,
    right: seat.x + radius,
    top: seat.y - radius,
    bottom: seat.y + radius,
  }
  const lane = lanes.find((entry) => seat.x >= entry.left && seat.x <= entry.right)
  if (!lane) return false
  if (box.left < lane.left + 2 || box.right > lane.right - 2) return false
  if (box.top < lane.top + 4 || box.bottom > lane.bottom - 4) return false
  return !obstacles.some((rect) => box.left < rect.right && box.right > rect.left && box.top < rect.bottom && box.bottom > rect.top)
}

// 朝空间大的一侧走,距离在该侧剩余范围内的 0.5–1 倍之间随机。
export function petWalkTarget(y, span, random = Math.random) {
  const roomUp = y - span.top
  const roomDown = span.bottom - y
  const room = Math.max(roomUp, roomDown)
  if (room < PET_MIN_WALK) return null
  const direction = roomDown >= roomUp ? 1 : -1
  const reachable = direction > 0 ? roomDown : roomUp
  if (reachable < PET_MIN_WALK) return null
  const reach = Math.round(PET_WALK_MIN + (Math.min(PET_WALK_MAX, reachable) - PET_WALK_MIN) * random())
  const target = Math.round(y + direction * reach)
  return target === y ? null : target
}

export function petWalkDuration(distance) {
  return Math.round(Math.min(6000, Math.max(900, (distance / PET_SPEED) * 1000)))
}

export function petFirstDelay(random = Math.random) {
  return 4000 + random() * 9000
}

export function petIdleDelay(random = Math.random) {
  return 9000 + random() * 18000
}

export function petRetryDelay(random = Math.random) {
  return 12000 + random() * 10000
}

export function petSleepMs(random = Math.random) {
  return 24000 + random() * 32000
}
