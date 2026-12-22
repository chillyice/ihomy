// 与后端 HomesteadTier 同口径：等级 → 一至九阶，以及格子左上角的阶位文案。
export const TIER_LEVELS = Object.freeze([1, 13, 25, 37, 50, 62, 75, 88, 100])
const ZH_DIGITS = ['一', '二', '三', '四', '五', '六', '七', '八', '九']

export function tierOfLevel(level) {
  const value = Number(level) || 0
  for (let index = TIER_LEVELS.length - 1; index > 0; index--) {
    if (value >= TIER_LEVELS[index]) return index + 1
  }
  return 1
}

/** 装备蓝本的阶位：实例优先带 tier，内容蓝本用 requireLevel 换算，旧蓝本退回工艺档位。 */
export function gearTier(piece) {
  const tier = Number(piece?.tier)
  if (tier > 0) return tier
  const level = Number(piece?.requireLevel)
  if (level > 0) return tierOfLevel(level)
  return Number(piece?.band) || 0
}

export function tierLabel(tier, locale = 'zh-CN') {
  const value = Math.floor(Number(tier) || 0)
  if (value < 1) return ''
  if (String(locale).toLowerCase().startsWith('zh')) return (ZH_DIGITS[value - 1] || String(value)) + '阶'
  return 'T' + value
}
