// 数量选择(买/卖/用/兑换共用):夹取、快捷档与合计口径。
// 与后端同式:合计只在总和上取整一次,拆单不会多赚(计划 §12.5)。

export const QTY_MIN = 1
export const QTY_MAX = 9999
export const USE_MAX = 99

/** 把任意输入夹到 [min,max] 的整数;空/非数字回落 min */
export function clampQty(value, { min = QTY_MIN, max = QTY_MAX } = {}) {
  const lo = Math.max(1, Math.floor(Number(min) || 1))
  const hi = Math.max(lo, Math.floor(Number(max) || lo))
  const raw = Math.floor(Number(value))
  if (!Number.isFinite(raw)) return lo
  return Math.min(hi, Math.max(lo, raw))
}

/** 快捷档:固定 1 / 10 / 100 / 全部(全部=当前上限),超出上限的档位不显示,重复值去掉 */
export function qtyPresets(max, { min = QTY_MIN } = {}) {
  const hi = clampQty(max, { min, max: QTY_MAX })
  const list = [1, 10, 100].filter((n) => n >= min && n < hi)
  list.push(hi)
  return [...new Set(list)]
}

/** 合计:floor(单价 × 数量 × (10000 + 加成bp) / 10000),只在总和上取整一次 */
export function qtyTotal(unitPrice, qty, bonusBp = 0) {
  const unit = Math.max(0, Number(unitPrice) || 0)
  const n = Math.max(0, Math.floor(Number(qty) || 0))
  const bp = Math.max(0, Math.floor(Number(bonusBp) || 0))
  return Math.floor((unit * n * (10000 + bp)) / 10000)
}

/** 铜板/积分够买几份(买与兑换共用);单价 0 或负数视为不限,回上限 */
export function affordableQty(budget, unitPrice, { max = QTY_MAX } = {}) {
  const price = Math.max(0, Number(unitPrice) || 0)
  const cap = clampQty(max, { max: QTY_MAX })
  if (price <= 0) return cap
  const buy = Math.floor(Math.max(0, Number(budget) || 0) / price)
  return clampQty(Math.min(cap, buy), { max: cap })
}
