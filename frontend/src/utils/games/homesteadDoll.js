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

// 库存按用途大类展示。部位、流派等仍由装备页筛选，不随工作线拆出零散小组。
const gearCategories = {
  weapon: ['WEAPON'],
  armor: ['HEAD', 'SHOULDER', 'BODY', 'CLOAK', 'HANDS', 'WRIST', 'WAIST', 'FEET'],
  accessory: ['NECK', 'RING', 'CHARM'],
  bag: ['BOX', 'SKIN'],
}
const categoryByFamily = new Map(Object.entries(gearCategories).flatMap(([key, families]) => families.map((family) => [family, key])))

export function groupGearByCategory(rows) {
  const groups = new Map([...Object.keys(gearCategories), 'quest', 'other'].map((key) => [key, []]))
  for (const piece of rows) {
    const category = piece.family?.startsWith('TASK_') ? 'quest' : categoryByFamily.get(piece.family) || 'other'
    groups.get(category).push(piece)
  }
  return [...groups].filter(([, pieces]) => pieces.length)
}

// 两页的同一件装备共用实例键。工具按编号唯一，行囊的容器阶位优先。
export function inventoryTile(row) {
  const tier = row.carryTier || row.tier || row.rank
  return {
    key: row.id == null ? 'TOOL:' + row.code : 'GEAR:' + row.id,
    id: row.id,
    code: row.code,
    name: row.enhance > 0 ? row.name + ' +' + row.enhance : row.name,
    tier,
    badge: tier ? 'T' + tier : null,
    icon: row.icon,
    wornSlot: row.wornSlot,
    locked: row.locked,
    pending: row.pending,
    reservedForMerge: row.reservedForMerge,
  }
}
