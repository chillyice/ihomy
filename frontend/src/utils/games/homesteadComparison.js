import { COMBAT_STATS, percentText, statKey, statValueText } from './homesteadStats'

const workLabels = {
  speedBp: 'speed',
  xpBp: 'xp',
  efficiencyBp: 'efficiency',
  yieldBp: 'yield',
  gatherProcessBp: 'gatherProcess',
  rareBp: 'rare',
  essenceBp: 'essence',
  saveBp: 'save',
  sellBonusBp: 'sell',
  powerBp: 'power',
  capHours: 'cap',
  taskWorkSpeedBp: 'taskWorkSpeed',
  taskWorkXpBp: 'taskWorkXp',
  taskDamageBp: 'taskDamage',
}

// 仅合并受益数值完全相同的技能。按技能分开的实际增益要保留，不能用物品标称值代替。
export function compareGear(snapshot, skills, sets, t) {
  const skillNames = new Map(skills.map((s) => [s.code, s.name]))
  const grouped = new Map()
  for (const { skill, key, before, after } of snapshot.work || []) {
    if (!skillNames.has(skill) || !Object.hasOwn(workLabels, key) || before === after) continue
    const id = [key, before, after].join('/')
    if (!grouped.has(id)) grouped.set(id, { id, key, before, after, targets: new Set() })
    grouped.get(id).targets.add(skill)
  }
  function change(id, name, before, after, format, statCode = id) {
    const delta = after - before
    return { id, statCode, name, before: format(before), after: format(after), delta, text: (delta > 0 ? '+' : '') + format(delta) }
  }
  const work = [...grouped.values()].map(({ id, key, before, after, targets }) => {
    const label = t('games.homestead.bonus.' + workLabels[key])
    const target =
      targets.size === skillNames.size ? '' : [...targets].map((code) => skillNames.get(code)).join(t('games.homestead.listSep'))
    const format = key === 'capHours' ? (h) => t('games.homestead.bonusCap', { h, label: '' }).trim() : percentText
    return change(id, target ? target + ' · ' + label : label, before, after, format, key)
  })
  const { before, after } = snapshot
  const combat = []
  if (before.power !== after.power)
    combat.push(change('power', t('games.homestead.gear.statsPower'), before.power, after.power, String, 'powerBp'))
  for (const { id } of COMBAT_STATS) {
    const cap = id === 'HP' ? 'maxHp' : id === 'MP' ? 'maxMp' : ''
    if (cap && before[cap] != null && after[cap] != null) {
      if (before[cap] !== after[cap]) combat.push(change(id, t('games.homestead.compareGear.' + cap), before[cap], after[cap], String))
      continue
    }
    const old = before.stats?.[id] || 0
    const now = after.stats?.[id] || 0
    if (old !== now) combat.push(change(id, t(statKey(id)), old, now, (n) => statValueText(id, n)))
  }
  const thresholds = sets.flatMap(({ code, name, steps }) => {
    const old = before.sets?.[code] || 0
    const now = after.sets?.[code] || 0
    return steps
      .filter(({ pieces }) => old >= pieces !== now >= pieces)
      .map(({ pieces, text }) => ({ id: code + '/' + pieces, name, pieces, text, gained: now >= pieces }))
  })
  return { work, combat, thresholds }
}

// 图样、工坊和已穿装备共用用途口径。专用工装偶然洗出的战斗词缀不改变其用途。
export function gearPurpose(row) {
  if (row.code?.startsWith('WORK_') || row.bagTiers || ['BOX', 'SKIN'].includes(row.slot)) return 'life'
  const lifestyle = row.workText || row.line || row.effectText || row.effects?.length
  const combat =
    row.weapon ||
    row.attackType ||
    row.power ||
    row.attrsText ||
    row.combatAffixText ||
    Object.values(row.stats || {}).some((value) => Number(value) > 0)
  return combat ? (lifestyle ? 'both' : 'battle') : 'life'
}

export function matchesGearUse(row, use) {
  if (use === 'ALL' || !use) return true
  const purpose = gearPurpose(row)
  if (use === 'LIFE') return purpose !== 'battle'
  if (use === 'COMBAT') return purpose !== 'life'
  return use !== 'BOTH' || purpose === 'both'
}

/** 升品只选可消耗的同部位实物，低风险的放在前面，顺序不影响原背包。 */
export function upgradeCandidates(pieces, base) {
  if (!base) return []
  return pieces
    .filter(
      (row) =>
        row.id !== base.id &&
        row.family === base.family &&
        row.quality === base.quality &&
        !row.wornSlot &&
        !row.locked &&
        !row.pending &&
        !row.reservedForMerge,
    )
    .sort(
      (a, b) =>
        Number(!!a.unique) - Number(!!b.unique) ||
        Number(!!a.inSavedLoadout) - Number(!!b.inSavedLoadout) ||
        (a.enhance || 0) - (b.enhance || 0) ||
        (a.gemCount || 0) - (b.gemCount || 0) ||
        (a.power || 0) - (b.power || 0) ||
        a.id - b.id,
    )
}

// 各行已经由服务端按实际动作和总上限裁过，不能再拿物品标称值去累加。
export function workSourceRows(sources, providers, t) {
  const rows = []
  for (const [id, stats] of Object.entries(sources || {})) {
    const label = providers[id]
    const group = id.split('/')[0]
    const name = Array.isArray(label) ? label.join(t('games.homestead.listSep')) : label
    const values = Object.entries(workLabels).flatMap(([key, code]) => {
      const value = Number(key === 'capHours' ? stats.extraCapHours : stats[key])
      if (!value) return []
      const text = key === 'capHours' ? t('games.homestead.bonusCap', { h: value, label: '' }).trim() : percentText(value)
      return [t('games.homestead.bonus.' + code) + ' ' + (value > 0 ? '+' : '') + text]
    })
    if (values.length)
      rows.push({
        id,
        label: name || t('games.homestead.preparation.' + (group === 'SET' ? 'GEAR' : group)),
        value: values.join(t('games.homestead.listSep')),
        building: group === 'BUILDING' ? id.split('/')[1] : undefined,
      })
  }
  return rows
}
