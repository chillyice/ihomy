import { sellAmount } from '@/utils/games/homestead'
import { clampQty } from '@/utils/games/qty'

// 赶集溢价仅覆盖当日剩余额度。服务端先拆价，再按整笔收入结算卖价加成。
export function directSale(item, orders, qty) {
  if (!(item?.qty > 0 && item.price > 0)) return null
  const count = clampQty(qty, { max: Math.min(9999, item.qty) })
  const order = orders?.find((row) => row.code === item.code)
  const extra = Math.min(count, order?.remaining || 0)
  const base = (order?.price || 0) * extra + (item.basePrice ?? item.price) * (count - extra)
  return { count, left: item.qty - count, ...sellAmount(base, item.sellBonusBp, item.sellCarryBp) }
}

// 客栈供货与赶集共享件数，超过额度的食饮保留在背包，不会按零价扣掉。
export function kitchenLimit(market) {
  return Math.max(0, (Number(market?.quota) || 0) - (Number(market?.used) || 0))
}

export function kitchenSale(item, market, qty) {
  const max = Math.min(item?.qty || 0, kitchenLimit(market))
  if (!(item?.kitchenPrice > 0 && max > 0)) return null
  const count = clampQty(qty, { max })
  return { count, left: item.qty - count, ...sellAmount(item.kitchenPrice * count, item.sellBonusBp, item.sellCarryBp) }
}
