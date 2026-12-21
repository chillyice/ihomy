// 路线只读图鉴的前件关系。分叉处列出所有可选首件，进入分支后可直接跳转同线各档。
export function weaponRoute(entries, row) {
  if (!row) return []
  const same = row.branch ? entries.filter((e) => e.row.branch === row.branch) : []
  const first = same.reduce((best, e) => (!best || best.row.requireLevel > e.row.requireLevel ? e : best), null)
  const root = first?.row.previousGear || first?.code || row.code
  const roots = new Set([root, ...same.map((e) => e.code)])
  const forks = entries.filter((e) => roots.has(e.row.previousGear))
  if (!same.length && !forks.length) return []
  const codes = new Set([root, ...forks.map((e) => e.code), ...same.map((e) => e.code)])
  return entries.filter((e) => codes.has(e.code)).sort((a, b) => a.row.requireLevel - b.row.requireLevel)
}

export function inheritedPieces(pieces, previous) {
  if (!previous) return []
  return pieces.filter(
    (item) =>
      item.code === previous &&
      !item.locked &&
      !item.wornSlot &&
      !item.inSavedLoadout &&
      !item.reservedForMerge &&
      !item.pending &&
      !item.hasAffixes,
  )
}
export function armament(def) {
  return {
    attackType: def.attackType,
    twoHanded: !!def.twoHanded,
    baseIntervalMs: def.baseIntervalMs,
    basicPercent: def.basicPercent,
    branch: def.branch,
    encounterBonus: def.encounterBonus,
    artLevel: Number(def.requireLevel) || 1,
    workLine: def.line,
    imprintSlot: ['NECK', 'CHARM'].includes(def.slot),
    previousGear: def.previousGear,
  }
}
