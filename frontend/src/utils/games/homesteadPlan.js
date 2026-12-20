import { ingredientBill, ingredientRuns } from './homestead'

// 修缮、交付与建造的用料已经是整份需求。保留入口位置，回来时重新向服务器核对库存和条件。
export function supplyGoal(pane, name, cost, focus) {
  const inputs = Array.isArray(cost)
    ? cost.map(({ item, qty }) => ({ item, qty }))
    : Object.entries(cost || {}).map(([item, qty]) => ({ item, qty }))
  return { pane, name, inputs, focus, runs: 1 }
}

// 只推导能定向取得的产物。随机一带、拆解回收、战斗掉落和稀有副产物仍由图鉴列出。
function sourceFor(item, routes, status, gatherMinimum) {
  const sources = []
  for (const { kind, def } of routes?.[item]?.sources || []) {
    if (kind !== 'action' || !def?.skill || !def.code || def.battle || def.zone || def.gatherAll || def.code.startsWith('RECYCLE_'))
      continue
    const amount = def.yields?.find((out) => out.item === item)
    if (!(amount?.qty > 0)) continue
    const state = status(def)
    if (state === 'HIDDEN') continue
    const rank = state === 'READY' ? 0 : state === 'MATERIALS' ? 1 : 2
    const minimum = def.inputs?.length ? 1 : Math.max(1, Number(gatherMinimum[def.skill]?.[def.level]) || 1)
    sources.push({ def, qty: Number(amount.qty) * minimum, state, rank })
  }
  return sources.sort((a, b) => a.rank - b.rank || a.def.level - b.def.level || b.qty - a.qty)[0]
}

/** 保留所有直系材料，再逐层拆缺口。一份库存和每批的余料只用一次。 */
export function materialPlan(inputs, runs, inventory, routes, status = () => 'READY', gatherMinimum = {}) {
  const count = Math.max(1, Math.floor(Number(runs) || 1))
  const stock = { ...inventory }
  const steps = new Map()
  const required = new Map()
  const path = new Set()

  function expand(recipe, units, depth) {
    const bill = ingredientBill(recipe, stock, units).map(({ item, qty }) => {
      required.set(item, (required.get(item) || 0) + qty)
      const have = Math.max(0, Number(stock[item]) || 0)
      const missing = Math.max(0, qty - have)
      stock[item] = Math.max(0, have - qty)
      return { item, qty, have, missing }
    })
    for (const { item, missing } of bill) {
      if (!missing) continue
      const source = depth < 12 && !path.has(item) ? sourceFor(item, routes, status, gatherMinimum) : null
      const step = steps.get(item) || { item, runs: 0, depth, action: source?.def || null, state: source?.state || 'GUIDE' }
      if (!source || step.state === 'GUIDE') {
        // 原料没有稳定来源或配方成环，只给图鉴，不生成无法兑现的制作建议。
        steps.set(item, { ...step, action: null, state: 'GUIDE', runs: 0 })
        continue
      }
      const batches = Math.ceil(missing / source.qty)
      path.add(item)
      expand(source.def.inputs, batches, depth + 1)
      path.delete(item)
      if (steps.get(item)?.state === 'GUIDE') continue
      stock[item] = (stock[item] || 0) + batches * source.qty - missing
      step.runs += batches
      step.depth = Math.max(step.depth, depth)
      steps.set(item, step)
    }
    return bill
  }

  const bill = expand(inputs, count, 0)
  // 预计的整批余料可用于减少下一步的开工次数，但在入库前仍属于总缺口。
  for (const step of steps.values()) step.missing = Math.max(0, required.get(step.item) - (inventory[step.item] || 0))
  return { bill, count, available: ingredientRuns(inputs, inventory), steps: [...steps.values()].sort((a, b) => b.depth - a.depth) }
}

// 背包与队尾分开算。后端给出的稀疏覆盖表已经扣完前序消耗，不能再减一次在途次数。
export function plannedMaterials(inputs, runs, inventory, routes, status, gatherMinimum, queue, tail) {
  const plan = materialPlan(inputs, runs, inventory, routes, status, gatherMinimum)
  const projected = tail ? { ...inventory, ...tail } : null
  const future = projected && materialPlan(inputs, runs, projected, routes, status, gatherMinimum)
  const steps = new Map(plan.steps.map((step) => [step.item, step]))
  const futureSteps = new Map()
  for (const step of future?.steps || []) {
    futureSteps.set(step.item, step)
    if (!steps.has(step.item)) steps.set(step.item, { ...step, missing: 0 })
  }
  plan.atTail = future?.available ?? null
  plan.bill = plan.bill.map((line) => ({ ...line, atTail: projected ? projected[line.item] || 0 : null }))
  plan.steps = [...steps.values()]
    .map((step) => {
      const next = futureSteps.get(step.item)
      const scheduled = plannedRuns(step, queue)
      if (!future) return { ...step, ...scheduled }
      const remaining = next?.runs || 0
      return { ...step, ...scheduled, remaining, covered: !next, tailMissing: next?.missing || 0 }
    })
    .sort((a, b) => b.depth - a.depth)
  return plan
}

/** 一项占一格，队列或来源不确定时保留逐项备料。仅在所有步骤可执行时提供整单操作。 */
export function supplySequence(row, runs, plan, pending, slots) {
  if (!row || !runs || !plan || !['READY', 'MATERIALS'].includes(row.state) || (pending && plan.atTail == null)) return null
  const jobs = []
  for (const step of plan.steps) {
    if (step.covered) continue
    if (!step.action || !['READY', 'MATERIALS'].includes(step.state) || !step.remaining || step.remaining > 9999) return null
    jobs.push({ actionCode: step.action.code, times: step.remaining, name: step.workName })
  }
  if (!jobs.length) return null
  jobs.push({ actionCode: row.code, times: runs, name: row.name })
  const free = Math.max(0, slots - pending)
  return { jobs, free, fits: jobs.length <= free }
}

// 只截取按依赖排好且能立即放进队列的前几步。成品未入队时，不能把它的配装套给备料工作。
export function queuePortion(sequence, outfit) {
  if (!sequence?.free || !sequence.jobs?.length) return null
  const jobs = sequence.jobs.slice(0, sequence.free)
  const complete = jobs.length === sequence.jobs.length
  return { jobs, complete, outfit: complete ? outfit : null }
}

// 依赖队列产出的加工单必须有明确批量；空白的持续订单仍按现有库存开工。
export function queueAdmission(state, runs, atTail) {
  const ready = state === 'READY'
  if (atTail == null) return { allowed: ready, check: false }
  if (!runs) return { allowed: ready && atTail > 0, check: false }
  const allowed = (ready || state === 'MATERIALS') && runs <= atTail
  return { allowed, check: allowed }
}

// 在途产物不能按库存抵扣。只标明同一工作还在做几次，避免让人再排一趟。
export function plannedRuns(step, queue) {
  const jobs = step.action ? queue.filter((j) => j.action === step.action.code && !j.foodOrder && !j.service && !j.battle) : []
  const endless = jobs.some((j) => !j.times)
  const pending = jobs.reduce((sum, job) => sum + Math.max(0, job.times - job.done), 0)
  return { endless, pending, remaining: endless ? 0 : Math.max(0, step.runs - pending) }
}

/** 采集次数按轮，加工按实际耗料份数。有限订单最后一轮只做剩余的份数。 */
export function batchEstimate(row, runs, preview) {
  if (!row || !runs) return null
  const eff = Math.max(0, Number(preview?.efficiencyBp) || 0) / 10000
  const processing = row.inputs.length > 0
  const minTimes = processing ? Math.ceil(runs / (1 + Math.ceil(eff))) : runs
  const maxTimes = processing ? Math.ceil(runs / (1 + Math.floor(eff))) : runs
  const perMs = preview?.perMs || row.perMs
  const outputs =
    row.zone || row.gatherAll
      ? []
      : row.outputs.map((out) => {
          // 采集以当前增益推算上下界，不把长期均值当成单次保底。
          const yieldRate = processing ? 0 : Math.max(0, Number(preview?.yieldBp) || 0) / 10000
          const low = Number(out.qty) || 0
          const high = Math.max(low, Number(out.qtyMax) || 0)
          const min = (low + Math.floor(low * yieldRate)) * (processing ? 1 : 1 + Math.floor(eff)) * runs
          const max = (high + Math.ceil(high * yieldRate)) * (processing ? 1 : 1 + Math.ceil(eff)) * runs
          return { ...out, qty: min, qtyMax: max }
        })
  const typical = processing ? Math.ceil(runs / (1 + eff)) : runs
  return { minMs: minTimes * perMs, maxMs: maxTimes * perMs, estimatedMs: typical * perMs, outputs }
}
