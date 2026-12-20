// 同一张配方只出现一次。用成品的真实用途分组，不能通过名字猜测，库存也不改变排列顺序。
export function workCategory(row) {
  const { category, buff } = row.product || {}
  if (row.zone) return 'ZONE'
  if (category === 'FOOD' || category === 'DRINK') return buff?.kind || category
  if (category === 'BOOSTER') return 'BOOSTER_' + (buff?.kind || 'OTHER')
  if (category === 'REPAIR' || category === 'SUPPLY') return category
  if (buff?.kind) return buff.kind
  return row.stage === 'SECOND' ? 'SECOND' : 'FIRST'
}

const groupOrder = [
  'FIRST',
  'SECOND',
  'SPEED',
  'XP',
  'HEAL',
  'RESTORE_MP',
  'REGEN_HP',
  'REGEN_MP',
  'POWER',
  'YIELD',
  'GATHER_PROCESS',
  'SAVE',
  'RARE',
  'EFFICIENCY',
  'WEAR_GUARD',
  'REPAIR',
  'SUPPLY',
]
export function workSections(rows) {
  const groups = new Map()
  for (const row of rows) {
    const key = workCategory(row)
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key).push(row)
  }
  const rank = (key) => {
    const i = groupOrder.indexOf(key.replace(/^BOOSTER_/, ''))
    return (key.startsWith('BOOSTER_') ? 100 : 0) + (i < 0 ? groupOrder.length : i)
  }
  return [...groups]
    .sort(([a], [b]) => rank(a) - rank(b))
    .map(([stage, list]) => ({
      stage,
      rows: list.sort((a, b) => a.level - b.level),
    }))
}

// 从工料谱取至多两项真实用途，不把随机掉落或同物拆回写进简介。
export function productUses(code, routes) {
  const results = new Set()
  for (const link of routes?.[code]?.uses || []) {
    if (link.kind !== 'action' || link.def.code?.startsWith('RECYCLE_') || link.def.battle) continue
    for (const output of link.def.yields || []) {
      if (output.item && output.item !== code) results.add(output.item)
      if (results.size >= 2) return [...results]
    }
  }
  return [...results]
}

// 解锁取决于等级和场地，不随收货或消耗材料改变筛选结果。
export function filterWorkSections(groups, stage, knownOnly) {
  const selected = stage ? groups.filter((group) => group.stage === stage) : groups
  if (!knownOnly) return selected
  return selected.map((group) => ({ ...group, rows: group.rows.filter((row) => !row.muted) })).filter((group) => group.rows.length)
}
