import { sellAmount } from './homestead'
import { firstAid } from './homesteadMeals'
import { clampQty, USE_MAX } from './qty'

// 老内容缓存未带限制时沿用原规则，结算和实际扣除份数由 /consume 返回。
export function consumeLimits(config) {
  return {
    active: Number(config?.active) || 3,
    perUse: Number(config?.perUse) || USE_MAX,
    durationMs: Number(config?.durationMs) || 24 * 3600000,
  }
}

export function mealBuffs(buffs) {
  return (buffs || []).filter((row) => row.remainingMs > 0 && row.kind !== 'WEAR_GUARD')
}

/** 和服务端相同，按物品续时。相同属性的另一种餐点仍要占新位置。 */
export function mealPlan(item, buffs, qty, limits, campaign, now) {
  if (item?.buff?.kind === 'RESTORE_MP') return null
  if (item?.buff?.kind === 'HEAL') {
    const status = firstAid(campaign, now)
    const max = !status.block && item.qty > 0 ? 1 : 0
    return { ...status, instant: true, count: max, max }
  }
  const unit = Number(item?.buff?.minutes) * 60000
  if (!(unit > 0)) return null
  const active = mealBuffs(buffs)
  const current = active.find((row) => row.item === item.code)
  const remaining = current?.remainingMs || 0
  const full = !current && active.length >= limits.active
  const room = Math.max(0, limits.durationMs - Math.ceil(remaining))
  const max = full ? 0 : Math.min(limits.perUse, Math.floor(room / unit), item.qty)
  const count = max > 0 ? clampQty(qty, { max }) : 0
  const added = count * unit
  const wait = full ? Math.min(...active.map((row) => row.remainingMs)) : Math.max(0, unit - room)
  return {
    remaining,
    added,
    after: remaining + added,
    count,
    max,
    full,
    wait,
    oldBp: current?.bp || 0,
    newBp: item.buff.bp,
    weaker: !!current && current.bp > item.buff.bp,
  }
}

/** 议价只用原价。谈成后每件独立掷一次溢价，只有首件成功时可用旧存档的余额。 */
export function bargainUnit(item, credit = item?.sellCarryBp) {
  const unit = Number(item?.basePrice)
  if (!(unit > 0)) return null
  const missBp = Math.min(10000, 7000 + Math.max(0, Number(item.bargainSaveBp) || 0))
  const bonus = sellAmount(unit, item.bargainPremiumBp, credit)
  return { hit: Math.floor(unit * 1.5) + bonus.extra, chance: bonus.carryBp / 100, miss: Math.floor((unit * missBp) / 10000) }
}
export function bargainRange(item, count) {
  const first = bargainUnit(item)
  if (!first || !(count > 0)) return null
  const next = bargainUnit(item, 0)
  const minHit = first.hit + next.hit * (count - 1)
  const maxHit = minHit + Number(first.chance > 0) + Number(next.chance > 0) * (count - 1)
  const misses = first.miss * count
  return { low: item.bargainRateBp >= 10000 ? minHit : misses, high: item.bargainRateBp <= 0 ? misses : maxHit }
}

export function swapTotals(item, offer, count) {
  if (!offer || !(count > 0)) return null
  const give = offer.sourceQty * count
  return { give, receive: offer.targetQty * count, left: item.qty - give }
}

/** 立即操作要守住每一步的用料，追加到队尾只看前序工作做完后还剩多少。 */
export function bagAvailability(item, panel, max, qty) {
  if (!item || !panel || max < 1) return null
  const swap = panel.mode === 'CONVERT' ? item.directedSwap?.find((one) => one.targetItemCode === panel.targetItemCode) : null
  const service = !!swap || panel.mode === 'TRADE'
  const unit = swap?.sourceQty || 1
  const fee = swap?.coins || 0
  const needed = clampQty(qty, { max }) * unit
  const cash = fee && item.tailCoins != null ? Math.floor(item.tailCoins / fee) : max
  const free = Math.min(max, Math.floor((item.spare ?? item.qty) / unit), cash)
  const tail = service && item.tailQty != null ? Math.min(max, Math.floor(item.tailQty / unit), cash) : null
  const reserved = Math.max(0, item.qty - (item.spare ?? item.qty))
  const left = tail != null && item.tailQty >= needed ? item.tailQty - needed : null
  return { free, tail, reserved, left, service, unit }
}
