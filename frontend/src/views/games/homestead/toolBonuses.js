// 工具详情的「图标 + 数值」加成:主手工具按阶与强化倍率折算,副手工具按阶位取固定值。
const EFFECT_STATS = {
  SPEED: 'speedBp',
  XP: 'xpBp',
  YIELD: 'yieldBp',
  RARE: 'rareBp',
  ESSENCE: 'essenceBp',
  EFFICIENCY: 'efficiencyBp',
  SAVE: 'saveBp',
  SELL_BONUS: 'sellBonusBp',
  POWER: 'powerBp',
  TASK_SPEED: 'taskSpeedBp',
  TASK_DAMAGE: 'taskDamageBp',
  GATHER_PROCESS: 'gatherProcessBp',
}

const OFFHAND_STATS = {
  OFF_GATHER: 'yieldBp',
  OFF_PROCESS: 'saveBp',
  OFF_SERVICE: 'efficiencyBp',
}

export const BONUS_META = Object.freeze({
  speedBp: { glyph: '⚡', label: 'speed' },
  xpBp: { glyph: '✨', label: 'xp' },
  yieldBp: { glyph: '🌾', label: 'yield' },
  rareBp: { glyph: '💎', label: 'rare' },
  essenceBp: { glyph: '🔮', label: 'essence' },
  efficiencyBp: { glyph: '♻️', label: 'efficiency' },
  saveBp: { glyph: '🪶', label: 'save' },
  sellBonusBp: { glyph: '🪙', label: 'sell' },
  powerBp: { glyph: '⚔️', label: 'power' },
  taskSpeedBp: { glyph: '🏃', label: 'taskSpeed' },
  taskDamageBp: { glyph: '🗡️', label: 'taskDamage' },
  gatherProcessBp: { glyph: '🪵', label: 'gatherProcess' },
})

function addBonus(rows, stat, bp) {
  const value = Math.floor(Number(bp) || 0)
  if (!stat || value <= 0) return
  const found = rows.find((row) => row.code === stat)
  if (found) found.bp += value
  else rows.push({ code: stat, bp: value })
}

/**
 * 工具本体的效果与当前辅材效果合成同一组加成,与 toolEffectLines 同一套折算口径。
 * @param {Array} effects 工具定义里的 effects(minTier 起作用)
 * @param {number} tier 当前阶
 * @param {number} multiplierBp 强化倍率(10000 = 不变)
 * @param {{ effects?: Array }} craftSpec 当前应用的辅材快照
 */
export function toolBonusRows(effects, tier, multiplierBp = 10000, craftSpec = null) {
  const rows = []
  const shown = Math.max(1, Number(tier) || 0)
  const multiplier = Number(multiplierBp) || 10000
  for (const effect of effects || []) {
    const minTier = Number(effect.minTier) || 1
    if (shown < minTier) continue
    const bp = Math.floor(((Number(effect.bp) || 0) * (shown - minTier + 1) * multiplier) / 10000)
    addBonus(rows, EFFECT_STATS[effect.kind], bp)
  }
  for (const effect of craftSpec?.effects || []) addBonus(rows, EFFECT_STATS[effect.kind], effect.bp)
  return rows
}

/** 副手工具(背篓/量斗/火钳)只有一项阶位加成 */
export function offhandBonusRows(code, bonusBp) {
  const rows = []
  addBonus(rows, OFFHAND_STATS[code], bonusBp)
  return rows
}
