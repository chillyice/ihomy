/**
 * 主动战斗技能栏编排:槽位最多 5 个,顺序就是施放优先级。
 * 只有已学会(learned)的技能能进栏,同一个技能只能占一格;触发条件跟着技能走,换位置不丢。
 */
export const MAX_SLOTS = 5
export const COMBAT_SCHOOLS = Object.freeze(['MELEE', 'RANGED', 'MAGIC', 'DEFENSE', 'COMMON', 'PASSIVE'])

/** 通用与防御会出现在多个流派的学习清单中，技能库按技能自身派别只展示一次。 */
export function skillLibrary(state, includeMissing = false) {
  const groups = new Map(COMBAT_SCHOOLS.map((school) => [school, []]))
  const seen = new Set()
  const active = (state?.schools || []).flatMap((row) => (includeMissing ? row.skills || [] : [...learnedSkills(row), ...studyBooks(row)]))
  const passives = (state?.passives || []).filter((skill) => includeMissing || skill.learned || Number(skill.bookQty) > 0)
  for (const skill of [...active, ...passives]) {
    if (seen.has(skill.code)) continue
    seen.add(skill.code)
    if (!groups.has(skill.school)) groups.set(skill.school, [])
    groups.get(skill.school).push(skill)
  }
  return [...groups].filter(([, entries]) => entries.length)
}

export const ALWAYS = Object.freeze({ kind: 'ALWAYS', value_bp: null })

/** 已获得的技能(没学会的不出现在可编排列表里) */
export function learnedSkills(row) {
  return (row?.skills || []).filter((one) => one.learned)
}

/** 背包里已有技能书、但还没学会的技能(只有这些才给「学习」入口) */
export function studyBooks(row) {
  return (row?.skills || []).filter((one) => !one.learned && Number(one.bookQty) > 0)
}

/**
 * 把一个技能放到指定槽位:没在栏里就插入(插到目标格之前),已在栏里就是换位。
 * index < 0 或越界 = 放到末尾;栏满且是新技能时不变。
 */
export function placeSkill(bar, code, index = -1, max = MAX_SLOTS) {
  if (!code) return [...bar]
  const at = bar.indexOf(code)
  if (at >= 0) return moveSkill(bar, at, index)
  if (bar.length >= max) return [...bar]
  const out = [...bar]
  const to = index < 0 || index > out.length ? out.length : index
  out.splice(to, 0, code)
  return out
}

/** 把栏内技能从 from 换到 to:换完这个技能正好落在 to 这一格,中间的格子依次让位 */
export function moveSkill(bar, from, to) {
  if (!Number.isInteger(from) || !Number.isInteger(to)) return [...bar]
  if (from < 0 || from >= bar.length || to < 0 || to >= bar.length || from === to) return [...bar]
  const out = [...bar]
  const [code] = out.splice(from, 1)
  out.splice(to, 0, code)
  return out
}

export function removeSkill(bar, index) {
  if (!Number.isInteger(index) || index < 0 || index >= bar.length) return [...bar]
  return bar.filter((_, at) => at !== index)
}

export function triggerAt(triggers, index) {
  return triggers?.[index] || ALWAYS
}

export function sameOrder(left, right) {
  return left.length === right.length && left.every((code, index) => code === right[index])
}

export function isThresholdKind(kind) {
  return kind === 'SELF_HP_BELOW' || kind === 'SELF_MP_BELOW'
}

/** 换触发方式:受控触发只有解控技能能选,其他技能选了也回落到「随时」 */
export function withKind(trigger, kind, code) {
  if (kind === 'ON_CONTROL' && code !== 'COMMON_CLEANSE') return { ...ALWAYS }
  return { kind, value_bp: isThresholdKind(kind) ? (trigger?.value_bp ?? 5000) : null }
}

/** 阈值按百分比存基点,1%–99% 之外夹住 */
export function withThreshold(trigger, percent) {
  const value = Math.round(Number(percent) * 100)
  const clamped = Number.isFinite(value) ? Math.min(9900, Math.max(100, value)) : 5000
  return { kind: trigger?.kind || 'ALWAYS', value_bp: clamped }
}
