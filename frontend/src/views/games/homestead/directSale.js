import { sellCoinsWithBonus } from '@/utils/games/homestead'
import { clampQty } from '@/utils/games/qty'

// 赶集溢价仅覆盖当日剩余额度。服务端先拆价，再按整笔收入结算卖价加成。
export function directSale(item, orders, qty) {
  if (!(item?.qty > 0 && item.price > 0)) return null
  const count = clampQty(qty, { max: Math.min(9999, item.qty) })
  const order = orders?.find((row) => row.code === item.code)
  const extra = Math.min(count, order?.remaining || 0)
  const base = (order?.price || 0) * extra + (item.basePrice ?? item.price) * (count - extra)
  return { count, left: item.qty - count, coins: sellCoinsWithBonus(base, item.sellBonusBp) }
}
