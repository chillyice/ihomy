// 战斗属性目录的前端镜像:键名与单位由后端 CombatStat 决定(顺序也是后端枚举顺序),
// 这里只负责分组、排序和展示格式。新增/改名属性时两边一起改,spec 会校验条目数。

export const STAT_GROUPS = Object.freeze(['BASE', 'OFFENSE', 'DEFENSE', 'UTILITY'])

/** 装备流派(武器按 attack_type 的组,护具/首饰另有 COMMON 通用线) */
export const GEAR_SCHOOLS = Object.freeze(['COMMON', 'MELEE', 'RANGED', 'MAGIC'])

/** id 必须与后端 CombatStat 枚举名一致;bp = true 表示万分比(10000 = 100%) */
export const COMBAT_STATS = Object.freeze([
  { id: 'HP', group: 'BASE', bp: false },
  { id: 'MP', group: 'BASE', bp: false },
  { id: 'HP_REGEN', group: 'BASE', bp: false },
  { id: 'MP_REGEN', group: 'BASE', bp: false },

  { id: 'ATK', group: 'OFFENSE', bp: false },
  { id: 'DEF', group: 'DEFENSE', bp: false },
  { id: 'ATK_MELEE', group: 'OFFENSE', bp: false },
  { id: 'ATK_RANGED', group: 'OFFENSE', bp: false },
  { id: 'ATK_MAGIC', group: 'OFFENSE', bp: false },
  { id: 'DEF_MELEE', group: 'DEFENSE', bp: false },
  { id: 'DEF_RANGED', group: 'DEFENSE', bp: false },
  { id: 'DEF_MAGIC', group: 'DEFENSE', bp: false },

  { id: 'ATK_METAL', group: 'OFFENSE', bp: false },
  { id: 'ATK_WOOD', group: 'OFFENSE', bp: false },
  { id: 'ATK_WATER', group: 'OFFENSE', bp: false },
  { id: 'ATK_FIRE', group: 'OFFENSE', bp: false },
  { id: 'ATK_EARTH', group: 'OFFENSE', bp: false },
  { id: 'RES_METAL', group: 'DEFENSE', bp: true },
  { id: 'RES_WOOD', group: 'DEFENSE', bp: true },
  { id: 'RES_WATER', group: 'DEFENSE', bp: true },
  { id: 'RES_FIRE', group: 'DEFENSE', bp: true },
  { id: 'RES_EARTH', group: 'DEFENSE', bp: true },

  { id: 'CRIT', group: 'OFFENSE', bp: true },
  { id: 'CRIT_DMG', group: 'OFFENSE', bp: true },
  { id: 'PIERCE', group: 'OFFENSE', bp: true },
  { id: 'ACCURACY', group: 'OFFENSE', bp: true },
  { id: 'SKILL_DMG', group: 'OFFENSE', bp: true },
  { id: 'BOSS_DMG', group: 'OFFENSE', bp: true },

  { id: 'DODGE_MELEE', group: 'DEFENSE', bp: true },
  { id: 'DODGE_RANGED', group: 'DEFENSE', bp: true },
  { id: 'DODGE_MAGIC', group: 'DEFENSE', bp: true },
  { id: 'BLOCK', group: 'DEFENSE', bp: true },
  { id: 'TENACITY', group: 'DEFENSE', bp: true },
  { id: 'CRIT_RESIST', group: 'DEFENSE', bp: true },
  { id: 'LIFESTEAL', group: 'DEFENSE', bp: true },
  { id: 'REFLECT', group: 'DEFENSE', bp: true },

  { id: 'ATK_SPEED', group: 'UTILITY', bp: true },
  { id: 'CAST_SPEED', group: 'UTILITY', bp: true },
  { id: 'CDR', group: 'UTILITY', bp: true },
  { id: 'MP_COST', group: 'UTILITY', bp: true },
  { id: 'HEAL_BONUS', group: 'UTILITY', bp: true },

  { id: 'XP_BONUS', group: 'UTILITY', bp: true },
  { id: 'RARE_BONUS', group: 'UTILITY', bp: true },
  { id: 'COIN_BONUS', group: 'UTILITY', bp: true },
  { id: 'SINGLE_DMG', group: 'OFFENSE', bp: true },
  { id: 'AREA_DMG', group: 'OFFENSE', bp: true },
  { id: 'BUFF_DURATION', group: 'UTILITY', bp: true },
])

const STAT_INDEX = new Map(COMBAT_STATS.map((stat) => [stat.id, stat]))

export function statMeta(id) {
  return STAT_INDEX.get(String(id || '').toUpperCase()) || null
}

/** i18n 键:games.homestead.stat.<小写 id> */
export function statKey(id) {
  return 'games.homestead.stat.' + String(id || '').toLowerCase()
}

/** 万分比 → 百分比文本,去掉多余的 0(1250 → 12.5%,2000 → 20%) */
export function percentText(bp) {
  const value = Math.round(Number(bp) || 0) / 100
  return (Number.isInteger(value) ? String(value) : value.toFixed(2).replace(/0+$/, '').replace(/\.$/, '')) + '%'
}

/** 单项展示文本:平铺值原样,万分比转百分比 */
export function statValueText(id, value) {
  const meta = statMeta(id)
  return meta?.bp ? percentText(value) : String(Math.round(Number(value) || 0))
}

/**
 * 按组切开一份后端属性表(只带正数项,顺序沿用目录)。
 * 返回 [{ group, rows:[{ id, bp, value, text }] }],空组不返回。
 */
export function groupedStats(stats) {
  const source = stats || {}
  return STAT_GROUPS.map((group) => ({
    group,
    rows: COMBAT_STATS.filter((meta) => meta.group === group && Number(source[meta.id]) > 0).map((meta) => ({
      id: meta.id,
      bp: meta.bp,
      value: Number(source[meta.id]) || 0,
      text: statValueText(meta.id, source[meta.id]),
    })),
  })).filter((block) => block.rows.length)
}

/** 招牌属性:按目录顺序取前 n 项(HP 这类基础项优先),供装备页一行摘要 */
export function topStats(stats, n = 3) {
  return COMBAT_STATS.filter((meta) => Number(stats?.[meta.id]) > 0)
    .slice(0, Math.max(0, n))
    .map((meta) => ({ id: meta.id, bp: meta.bp, value: Number(stats[meta.id]) || 0, text: statValueText(meta.id, stats[meta.id]) }))
}
