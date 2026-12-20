import { ingredientRuns } from './homestead'

// 只预选工作，不开始或消耗。周常优先能一次备齐的工作；都缺料时选择最早的可解锁配方。
export function suggestedJobs(actions, wanted = 1) {
  return actions
    .filter((a) => !a.battle && !a.zone && !a.gatherAll && ['READY', 'MATERIALS'].includes(a.state))
    .sort((a, b) => {
      const rank = (j) => (j.state === 'MATERIALS' ? 2 : !j.inputs?.length || j.stockRuns >= wanted ? 0 : 1)
      const rate = (j) => j.xp / Math.max(1, j.perMs)
      return rank(a) - rank(b) || (a.state === 'MATERIALS' ? a.level - b.level : b.level - a.level) || rate(b) - rate(a)
    })
}

export function scheduledWork(actions, queue, left) {
  const codes = new Set(actions.map((job) => job.code))
  return queue
    .filter((job) => codes.has(job.action) && !job.foodOrder && !job.battle && !job.service)
    .reduce((n, j) => (j.times ? n + Math.max(0, j.times - j.done) : left), 0)
}

// 手札劳作同时推进交付，先做当章缺少的成品和原料。每批只做到缺口，避免白耗材料。
export function weeklyPlan(row, actions, inventory, queue, steps = []) {
  const left = Math.max(0, row.target - row.progress)
  const wanted = Math.max(0, left - scheduledWork(actions, queue, left))
  if (!wanted) return null
  const jobs = actions.map((job) => ({ ...job, stockRuns: ingredientRuns(job.rawInputs || job.inputs, inventory) }))
  const needed = steps.filter((step) => step.remaining > 0 && step.action?.skill === row.skill)
  const possible = suggestedJobs(jobs, wanted)
  const step =
    needed.find((entry) => possible.some((job) => job.code === entry.action.code && job.state === 'READY')) ||
    needed.find((entry) => possible.some((job) => job.code === entry.action.code))
  const job = step ? possible.find((job) => job.code === step.action.code) : possible[0]
  if (!job) return null
  if (step) return { code: job.code, skill: row.skill, runs: Math.min(wanted, step.remaining, job.stockRuns || wanted) }
  return { code: job.code, skill: row.skill, runs: Math.min(wanted, job.stockRuns || wanted) }
}

// 以一段离线时间能做完的完整轮数为准，加工只计每轮确定执行的份数。
// 不假定途中能升级或继续吃喝，也不提前改写玩家的长单。
export function offlineBatch(preview, runs) {
  const hours = Number(preview?.capHours)
  if (!(hours > 0 && preview.perMs > 0 && runs > 0)) return null
  const rounds = Math.floor((hours * 3600000) / preview.perMs)
  const extra = preview.stockLimited ? Math.floor(Math.max(0, Number(preview.efficiencyBp) || 0) / 10000) : 0
  const count = rounds * (1 + extra)
  return count > 0 && count < runs && count < 9999 ? { hours, count } : null
}

// 稀有发现按场景累计。普通同阶不同原料共用一条记录，120/140 级工法各有自己的进度。
export function discoveryOverview(actions, progress, skill) {
  const byKey = new Map()
  for (const action of actions) {
    for (const reward of action.discoveries || []) {
      if (reward.key && !byKey.has(reward.key)) byKey.set(reward.key, action)
    }
  }
  return progress
    .map((p) => {
      const action = byKey.get(p.key)
      const percent = Math.min(100, (p.points * 100) / p.threshold)
      return { ...p, action, percent }
    })
    .filter((r) => r.action?.skill === skill || (!r.action && r.available))
    .sort((a, b) => Number(!!b.available) - Number(!!a.available) || b.percent - a.percent)
}

export function discoveryEstimate(drop, pointsPerUnit, efficiencyBp) {
  if (!(drop.threshold > 0 && pointsPerUnit > 0)) return null
  const points = (Number(drop.points) || 0) % drop.threshold
  const units = Math.ceil((drop.threshold - points) / pointsPerUnit)
  const efficiency = Math.max(0, Number(efficiencyBp) || 0) / 10000
  return {
    percent: (points * 100) / drop.threshold,
    perUnit: (100 * pointsPerUnit) / drop.threshold,
    fastest: Math.ceil(units / (1 + Math.ceil(efficiency))),
    slowest: Math.ceil(units / (1 + Math.floor(efficiency))),
  }
}

/** 仅计算这一批新累积的整件数，已能领取的整件与随机精华均不计入。 */
export function discoveryBatch(drop, pointsPerUnit, efficiencyBp, runs) {
  if (!(drop.threshold > 0 && pointsPerUnit > 0 && runs > 0)) return null
  const saved = (Number(drop.points) || 0) % drop.threshold
  const efficiency = Math.max(0, Number(efficiencyBp) || 0) / 10000
  const units = (bonus) => Math.floor((saved + pointsPerUnit * (1 + bonus) * runs) / drop.threshold) * (drop.qty || 1)
  const low = units(Math.floor(efficiency))
  const high = units(Math.ceil(efficiency))
  return high > 0 ? { low, high } : null
}
