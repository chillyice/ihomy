// 工具详情的「图标 + 数值」加成:主手工具按阶与强化倍率折算,副手工具按阶位取固定值。
export const EFFECT_STATS = {
  SPEED: 'speedBp',
  XP: 'xpBp',
  YIELD: 'yieldBp',
  RARE: 'rareBp',
  ESSENCE: 'essenceBp',
  EFFICIENCY: 'efficiencyBp',
  SAVE: 'saveBp',
  SELL_BONUS: 'sellBonusBp',
  POWER: 'powerBp',
  TASK_WORK_SPEED: 'taskWorkSpeedBp',
  TASK_WORK_XP: 'taskWorkXpBp',
  TASK_DAMAGE: 'taskDamageBp',
  GATHER_PROCESS: 'gatherProcessBp',
  WEAR_GUARD: 'wearGuard',
  OFFLINE_CAP: 'capHours',
}

const OFFHAND_STATS = {
  OFF_GATHER: 'yieldBp',
  OFF_PROCESS: 'saveBp',
  OFF_SERVICE: 'efficiencyBp',
}

export const BONUS_META = Object.freeze({
  capHours: { glyph: '⏳', label: 'cap' },
  wearGuard: { glyph: '🛡️' },
  speedBp: { glyph: '⚡', label: 'speed' },
  xpBp: { glyph: '✨', label: 'xp' },
  yieldBp: { glyph: '🌾', label: 'yield' },
  rareBp: { glyph: '💎', label: 'rare' },
  essenceBp: { glyph: '🔮', label: 'essence' },
  efficiencyBp: { glyph: '♻️', label: 'efficiency' },
  saveBp: { glyph: '🪶', label: 'save' },
  sellBonusBp: { glyph: '🪙', label: 'sell' },
  powerBp: { glyph: '⚔️', label: 'power' },
  taskWorkSpeedBp: { glyph: '🏃', label: 'taskWorkSpeed' },
  taskWorkXpBp: { glyph: '✨', label: 'taskWorkXp' },
  taskDamageBp: { glyph: '🗡️', label: 'taskDamage' },
  gatherProcessBp: { glyph: '🪵', label: 'gatherProcess' },
})

function addBonus(rows, stat, bp, target = '') {
  const value = Math.floor(Number(bp) || 0)
  if (!stat || value <= 0) return
  const found = rows.find((row) => row.code === stat && (row.target || '') === target)
  if (found) found.bp += value
  else rows.push({ code: stat, bp: value, ...(target && { target }) })
}

/**
 * 工具本体的效果与当前辅材效果合成同一组加成,与 toolEffectLines 同一套折算口径。
 * @param {Array} effects 工具定义里的 effects(minTier 起作用)
 * @param {number} tier 当前阶
 * @param {number} multiplierBp 强化倍率(10000 = 不变)
 * @param {{ effects?: Array }} craftSpec 当前应用的辅材快照
 */
export function toolBonusRows(effects, tier, multiplierBp = 10000, craftSpec = null, crownSpeed = 0) {
  const rows = []
  const shown = Math.max(1, Number(tier) || 0)
  const multiplier = Number(multiplierBp) || 10000
  for (const effect of effects || []) {
    const minTier = Number(effect.minTier) || 1
    if (shown < minTier) continue
    const bp = Math.floor(((Number(effect.bp) || 0) * (shown - minTier + 1) * multiplier) / 10000)
    addBonus(rows, EFFECT_STATS[effect.kind], bp)
  }
  addBonus(rows, 'speedBp', crownSpeed)
  for (const effect of craftSpec?.effects || []) {
    const phase = effect.target?.match(/_(PREP|MIX|MATURE|FINISH)$/)?.[1]
    addBonus(rows, EFFECT_STATS[effect.kind], effect.bp, phase)
  }
  return rows
}

/** 副手工具(背篓/量斗/火钳)只有一项阶位加成 */
export function offhandBonusRows(code, bonusBp) {
  const rows = []
  addBonus(rows, OFFHAND_STATS[code], bonusBp)
  return rows
}

// 成品战斗属性已经计入战斗词缀、辅材与战斗宝石。生活加成只合并作用范围相同的数值。
export function gearBonusRows(effects, craftSpec, gems, skill) {
  const rows = []
  const active = craftSpec?.stances?.[craftSpec.stance] || craftSpec
  for (const effect of [...(effects || []), ...(active?.effects || []), ...(gems || [])]) {
    const { kind, target, bp, hours } = effect
    if (target === 'COMBAT') continue
    const scope = !target || target === 'ALL' || target === 'ACTION' ? '' : target
    addBonus(rows, EFFECT_STATS[kind], kind === 'OFFLINE_CAP' ? hours : bp, scope)
  }
  // 本门专属与全局同项并存时，必须区分目标。只有一项时由下方技能行说明。
  for (const row of rows) {
    if (row.target === skill && !rows.some((other) => other !== row && other.code === row.code)) delete row.target
  }
  return rows
}
