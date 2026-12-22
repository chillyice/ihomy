// 快照里的单件时长与已走毫秒换算成本机时间轴。这里只负责读条，不推算奖励。
export const workClock = Symbol('work-clock')
const DAY = 86400000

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

// 已开工的场地保留开工时的工期，新建和旧版快照才取当前目录。
export function siteSchedule(site, step) {
  const { startedAt, constructionAt, finishAt } = site || {}
  if (!(startedAt > 0 && constructionAt >= startedAt && finishAt > constructionAt)) return step
  return { planningDays: (constructionAt - startedAt) / DAY, buildingDays: (finishAt - constructionAt) / DAY }
}

export function nextProjectFinish(state) {
  let next = Infinity
  for (const jobs of [state?.buildings, state?.player?.projects]) {
    for (const job of jobs || []) {
      if (job.finishAt > 0) next = Math.min(next, job.finishAt)
    }
  }
  return next
}

// 效率只放大每次执行的份额，不缩短工期。最后一轮按服务端预计的剩余时长停表。
export function serviceTiming(anchor, job) {
  if (!job) return null
  const left = Math.max(0, job.qty - (job.done || 0))
  const elapsed = Number(job.unitElapsedMs) || 0
  const cycles = job.remainingMs == null ? left : Math.ceil((job.remainingMs + elapsed) / job.perMs)
  return left && cycles > 0 ? workTiming(anchor, job.perMs, elapsed, Math.min(left, cycles)) : workTiming(anchor, job.perMs, job.perMs, 1)
}

export function workDuration(ms, t) {
  const seconds = Math.max(0, Math.ceil((Number(ms) || 0) / 1000))
  const minutes = Math.floor(seconds / 60)
  const hours = Math.floor(minutes / 60)
  if (hours >= 24) return t('games.homestead.serviceJob.etaDay', { d: Math.floor(hours / 24), h: hours % 24 })
  if (hours) return t('games.homestead.serviceJob.etaHour', { h: hours, m: minutes % 60 })
  if (minutes) return t('games.homestead.serviceJob.etaMinute', { m: minutes, s: seconds % 60 })
  return t('games.homestead.serviceJob.etaSecond', { s: seconds })
}
