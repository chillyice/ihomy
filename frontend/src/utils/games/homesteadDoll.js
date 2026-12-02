// 两种配装共用 4×4 面板的身体和手位，末行两侧放随身行囊。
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
