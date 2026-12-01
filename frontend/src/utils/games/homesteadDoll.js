// 纸娃娃布局:14 个穿戴格围着人形分左右两列,主手/副手落在底行。
// 这里只描述「哪个格在哪一侧」,具体名字/已穿内容由页面从 /state 的 slotRows 里回填;
// 顺序即同一列内的自上而下顺序。守门见 homesteadDoll.spec.js(格数与后端 GEAR_SLOTS 同为 14)。
export const DOLL_SIDES = Object.freeze({
  LEFT: 'LEFT',
  RIGHT: 'RIGHT',
  BOTTOM: 'BOTTOM',
})

/** 14 格:左侧六件、右侧六件、底行主手与副手 */
export const DOLL_SLOTS = Object.freeze([
  { code: 'HEAD', side: DOLL_SIDES.LEFT },
  { code: 'NECK', side: DOLL_SIDES.LEFT },
  { code: 'SHOULDER', side: DOLL_SIDES.LEFT },
  { code: 'BODY', side: DOLL_SIDES.LEFT },
  { code: 'CLOAK', side: DOLL_SIDES.LEFT },
  { code: 'WRIST', side: DOLL_SIDES.LEFT },
  { code: 'HANDS', side: DOLL_SIDES.RIGHT },
  { code: 'WAIST', side: DOLL_SIDES.RIGHT },
  { code: 'FEET', side: DOLL_SIDES.RIGHT },
  { code: 'RING_A', side: DOLL_SIDES.RIGHT },
  { code: 'RING_B', side: DOLL_SIDES.RIGHT },
  { code: 'CHARM', side: DOLL_SIDES.RIGHT },
  { code: 'WEAPON', side: DOLL_SIDES.BOTTOM },
  { code: 'OFF_HAND', side: DOLL_SIDES.BOTTOM },
])

/** 随身行囊两槽(食盒/水囊):只放随身食水,与穿戴格分开,不进换装预设 */
export const DOLL_CARRY = Object.freeze(['BOX', 'SKIN'])

/** 某一侧的格子(保持自上而下的声明顺序) */
export function dollSlots(side) {
  return DOLL_SLOTS.filter((slot) => slot.side === side)
}

/** 按格取布局项,不认识的格返回 null */
export function dollSlot(code) {
  return DOLL_SLOTS.find((slot) => slot.code === code) || null
}
