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

const offhandIcons = { OFF_GATHER: '🧺', OFF_PROCESS: '🥣', OFF_SERVICE: '🛠️' }

/**
 * 手位上的工具:工具和武器都是装备,手位被武器(或双手武器占掉的副手)占住时视为已卸下,
 * 只有空手才显示当前技能的工具,不和武器并排展示。
 */
export function handTool(code, workHands, occupied = false) {
  if (occupied) return null
  if (code === 'WEAPON' && workHands.primary) {
    return { name: workHands.primary, icon: workHands.primaryIcon || '🛠️', enhance: workHands.primaryEnhance }
  }
  const tool = workHands.secondary
  if (code === 'OFF_HAND' && tool?.rank) {
    return { name: tool.name, icon: offhandIcons[tool.code] || '🛠️', bonusText: tool.bonusText }
  }
  return null
}

const gearCategories = {
  weapon: ['WEAPON'],
  armor: ['HEAD', 'SHOULDER', 'BODY', 'CLOAK', 'HANDS', 'WRIST', 'WAIST', 'FEET'],
  accessory: ['NECK', 'RING', 'CHARM'],
  bag: ['BOX', 'SKIN'],
  quest: ['TASK_BADGE', 'TASK_BANNER', 'TASK_BRACER'],
}
const categoryByFamily = new Map(Object.entries(gearCategories).flatMap(([key, families]) => families.map((family) => [family, key])))

export function groupGear(rows) {
  const groups = new Map([...Object.keys(gearCategories), 'other'].map((key) => [key, []]))
  for (const piece of rows) groups.get(categoryByFamily.get(piece.family) || 'other').push(piece)
  return [...groups].filter(([, pieces]) => pieces.length)
}
