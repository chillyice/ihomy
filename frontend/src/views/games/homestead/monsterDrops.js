import { battleDropRows } from '@/utils/games/homestead'
import { battlePatterns } from '@/utils/games/homesteadBattle'
import { fixedBooks, monsterBooks } from '@/utils/games/homesteadItems'

function scaledQty(base, grade) {
  const count = (base * (grade?.loot_bp ?? 10000)) / 10000
  return Number.isInteger(count) ? count : Math.floor(count) + '–' + Math.ceil(count)
}

// 怪物、难度和站位均来自战报或备战选择。随从只判定第一种素材和自身的秘籍。
export function encounterDrops({ action, code, map, grade, rates, rareBp, companion, campaign, learned }) {
  if (!action?.battle) return []
  const boss = map?.boss === code
  const rows = monsterBooks(action, map, code, rates, grade?.code)
  if (companion) {
    const item = action.yields?.[0]?.item
    if (item) rows.unshift({ item, qty: scaledQty(1, grade), ppm: 550000 })
    return rows
  }
  rows.unshift(...battleDropRows(action, grade, rareBp))
  if (boss && map.shard) {
    // 固定通关碎片与怪物额外掉落的同名碎片必须分开，额外一份才按稀有概率计算。
    for (const row of rows) if (row.item === map.shard) row.extra = true
    rows.unshift({ item: map.shard, qty: scaledQty(map.deep ? 2 : 1, grade), ppm: 1000000 })
  }
  const patterns = campaign?.trailPatterns?.[code]
  if (patterns?.length && rates?.special) rows.push({ patterns, ppm: rates.special, qty: 1 })
  if (boss) {
    for (const row of battlePatterns({ rates, map, grade, rareBp, learned, progress: campaign?.foldProgress })) {
      const pattern = { openingPlan: 'BP_BLADE_OPEN', foldPlan: 'BP_BLADE_FOLD' }[row.kind]
      rows.push({ ...row, qty: 1, ...(pattern ? { patterns: [pattern] } : {}) })
    }
  }
  return rows
}

export function wildDrops(index, code, region) {
  const foe = index?.flatMap((route) => route.foes).find((row) => 'WILD_' + row.id === code)
  if (!foe) return []
  const double = /_B(?:_TREK)?$/.test(region) && (foe.id % 4 === 3 || region.endsWith('_TREK'))
  return [{ item: foe.drop, qty: double ? 2 : 1, ppm: 1000000 }, ...fixedBooks(foe.books, foe.bookPpm)]
}
