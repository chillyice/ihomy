// 只预估从上次服务端结算后能完成的整批数。随机、稀有和精华不预支，收取以回执为准。
export function apprenticeProjection(row, action, keepBp, nowMs) {
  const current = !action || action.code === row.action
  const base = current && row.perMs != null ? Number(row.perMs) : Number(action?.perMs ?? Math.round(Number(action?.seconds) * 1000))
  const speedBp = Number(current && row.effects?.speedBp ? row.effects.speedBp : keepBp) || 4000
  const cycleMs = current && row.cycleMs ? Number(row.cycleMs) : base > 0 && speedBp > 0 ? Math.ceil((base * 10000) / speedBp) : 0
  let budget = Number(row.pendingCapMs) || Infinity
  if (row.remainingMs != null) budget = Math.min(budget, Math.max(0, Number(row.remainingMs)))
  if (Number(row.cooldownLeftMs) > 0) budget = 0
  const elapsed = row.hired && row.lastSettleAt ? Math.min(budget, Math.max(0, nowMs - Number(row.lastSettleAt))) : 0
  const runs = cycleMs > 0 ? Math.floor(elapsed / cycleMs) : 0
  const random = current && !!(row.randomPool || action?.randomPool)
  const yieldBp = Number(row.effects?.yieldBp) || 10000
  const outputs = random
    ? []
    : (action?.yields || [])
        .filter((y) => y.qty > 0)
        .map((y) => {
          const avg = Math.floor((y.qty + Math.max(y.qty, y.qtyMax || 0) + 1) / 2)
          const qty = Math.max(0, Math.floor((avg * yieldBp) / 10000))
          return { item: y.item, qty, hourly: cycleMs && qty ? Math.floor((qty * 3600000) / cycleMs) : 0 }
        })
        .filter((y) => y.qty > 0)
  if (!outputs.length && current && !random) {
    const kind = row.workKind || action?.kind
    const code = row.action || action?.code || ''
    if (kind === 'GEM' && code.startsWith('GEM:')) {
      outputs.push({ item: code.slice(4), qty: 1, hourly: cycleMs ? Math.floor(3600000 / cycleMs) : 0 })
    } else if (kind === 'CONVERT' && action?.target) {
      const qty = Math.max(1, Number(action.targetQty) || 2)
      outputs.push({ item: action.target, qty, hourly: cycleMs ? Math.floor((qty * 3600000) / cycleMs) : 0 })
    }
  }
  const held = new Map((row.pending || []).map((r) => [r.item, r.qty]))
  if (runs) for (const y of outputs) held.set(y.item, (held.get(y.item) || 0) + runs * y.qty)
  const ready = !!held.size || !!(runs && (random || outputs.length))
  return {
    cycleMs,
    runs,
    outputs,
    random,
    nextMs: cycleMs ? cycleMs - (elapsed % cycleMs) : 0,
    ready,
    unconfirmed: !!(runs && (random || outputs.length)),
    stock: [...held].map(([item, qty]) => ({ item, qty })),
  }
}

export function gatherTargets(jobs, skills) {
  const levels = new Map(skills.map((row) => [row.code, row.level]))
  const result = {}
  for (const job of jobs) {
    if (job.level > (levels.get(job.skill) || 1)) continue
    const list = (result[job.skill] ||= [])
    for (const target of job.targets) {
      if (!list.some((row) => row.action === target.action)) list.push({ ...target, tier: job.tier })
    }
  }
  return result
}

export const apprenticeSupplyKey = Symbol('apprenticeSupply')

// 场上学徒的待领产物不进背包估算。只有确认收取后的新快照才能改变可开工次数。
export function apprenticeStock(apprentice, actions, nowMs) {
  const available = new Map()
  for (const row of apprentice?.rows || []) {
    if (!row.hired) continue
    const plan = apprenticeProjection(row, actions?.[row.action], apprentice.keepBp, nowMs)
    for (const { item, qty } of plan.stock) {
      if (qty > 0) available.set(item, { item, qty, skill: row.skill, projected: plan.unconfirmed })
    }
  }
  return available
}

export function usefulStock(steps, stock) {
  const skills = new Set()
  const matching = []
  for (const step of steps || []) {
    if (step.covered || (!step.missing && !step.tailMissing)) continue
    const found = stock?.get(step.item)
    if (!found || skills.has(found.skill)) continue
    skills.add(found.skill)
    matching.push({ ...found, name: step.name })
  }
  return matching
}
