// 身体、主副手与随身行囊共用 4×4 面板。
export const DOLL_SLOTS = Object.freeze([
  { code: 'CLOAK', row: 1, col: 1, icon: '🧥' },
  { code: 'HEAD', row: 1, col: 2, icon: '👒' },
  { code: 'SHOULDER', row: 1, col: 3, icon: '🛡️' },
  { code: 'NECK', row: 1, col: 4, icon: '📿' },
  { code: 'WEAPON', row: 2, col: 1, icon: '⚔️' },
  { code: 'BODY', row: 2, col: 2, icon: '🥋' },
  { code: 'OFF_HAND', row: 2, col: 3, icon: '🗡️' },
  { code: 'RING_A', row: 2, col: 4, icon: '💍' },
  { code: 'HANDS', row: 3, col: 1, icon: '🧤' },
  { code: 'WAIST', row: 3, col: 2, icon: '🪢' },
  { code: 'WRIST', row: 3, col: 3, icon: '📿' },
  { code: 'RING_B', row: 3, col: 4, icon: '💍' },
  { code: 'FEET', row: 4, col: 2, icon: '🥾' },
  { code: 'CHARM', row: 4, col: 4, icon: '🧿' },
])

/** 随身食水独立于穿戴格，不进换装预设。 */
export const DOLL_CARRY = Object.freeze([
  { bag: 'FOOD', row: 4, col: 1, icon: '🍱' },
  { bag: 'DRINK', row: 4, col: 3, icon: '🫗' },
])

export const OFFHAND_ICONS = Object.freeze({ OFF_GATHER: '🧺', OFF_PROCESS: '🥣', OFF_SERVICE: '🛠️' })
export const offhandIcon = (code) => OFFHAND_ICONS[code] || '🛠️'

// 库存按穿戴槽分组:武器在前,身体各槽各一组;行囊两袋并成一组,任务三格并成一组。
// 工具不是掉落实例,由 GearPane 单独拼一组(工具也是装备,只占主手/副手)。
const gearGroupOrder = [
  'WEAPON',
  'HEAD',
  'NECK',
  'SHOULDER',
  'BODY',
  'CLOAK',
  'WRIST',
  'HANDS',
  'WAIST',
  'FEET',
  'RING',
  'CHARM',
  'CARRY',
  'TASK',
]
const groupOfFamily = (family) =>
  family === 'BOX' || family === 'SKIN' ? 'CARRY' : String(family || '').startsWith('TASK_') ? 'TASK' : family

// 工作装备带蓝本工作线(line=技能码):同槽内按线再分组,键形如 HEAD:ALCHEMY;行囊/任务合并组不拆线。
const groupKeyOf = (piece) => {
  const family = groupOfFamily(piece.family)
  return piece.line && family !== 'CARRY' && family !== 'TASK' ? `${family}:${piece.line}` : family
}

export function groupGearBySlot(rows) {
  const order = new Map(gearGroupOrder.map((key, index) => [key, index]))
  const buckets = new Map()
  const other = []
  for (const piece of rows) {
    const key = groupKeyOf(piece)
    if (!order.has(key.split(':')[0])) {
      other.push(piece)
      continue
    }
    const bucket = buckets.get(key) || []
    bucket.push(piece)
    buckets.set(key, bucket)
  }
  // 同槽内先放没登记工作线的混装件,再按工作线码排;槽位顺序仍按 gearGroupOrder
  const rank = (key) => {
    const [family, line] = key.split(':')
    return [order.get(family), line ? 1 : 0, line || '']
  }
  const out = [...buckets].sort((a, b) => {
    const [fa, la, sa] = rank(a[0])
    const [fb, lb, sb] = rank(b[0])
    return fa - fb || la - lb || sa.localeCompare(sb)
  })
  if (other.length) out.push(['OTHER', other])
  return out
}
