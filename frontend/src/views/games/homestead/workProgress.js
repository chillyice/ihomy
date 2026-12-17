// 快照里的单件时长与已走毫秒换算成本机时间轴。这里只负责读条，不推算奖励。
export const workClock = Symbol('work-clock')

export function workTiming(anchor, unitMs, elapsed = 0, cycles = Infinity) {
  if (!(unitMs > 0) || !(cycles > 0)) return null
  return { start: anchor - Math.max(0, Number(elapsed) || 0), unit: Number(unitMs), cycles }
}

// 有限工单最后一件停在满格，等服务端确认后再切换到下一件。
export function workPercent(timer, now) {
  if (!timer) return 0
  const spent = Math.max(0, now - timer.start)
  return spent >= timer.cycles * timer.unit ? 100 : Math.floor(((spent % timer.unit) / timer.unit) * 100)
}

// 以截止时刻还原整段工期，避免刷新、离线返回或切到另一处场地时从零起跑。
export function projectTiming(anchor, serverNow, finish, duration) {
  if (!finish || !(duration > 0)) return null
  return workTiming(anchor, duration, duration - (finish - serverNow), 1)
}
