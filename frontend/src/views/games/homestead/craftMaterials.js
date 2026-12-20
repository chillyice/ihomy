import { formatGearEffect } from '@/utils/games/homestead'
import { percentText, statKey, statValueText } from '@/utils/games/homesteadStats'

// 服务端以工位标识配方，用增益线区分两种辅材。高阶配方的同线低阶材料是替代品。
export function craftLines(options, selected) {
  const groups = new Map()
  const seen = new Set()
  for (const slot of ['structure', 'process']) {
    for (const material of options?.[slot] || []) {
      if (seen.has(material.item)) continue
      seen.add(material.item)
      if (!groups.has(material.line)) groups.set(material.line, [])
      groups.get(material.line).push({ ...material, slot })
    }
  }
  return [...groups].map(([line, materials]) => {
    materials.sort((a, b) => b.tier - a.tier)
    const active = materials.find((row) => row.item === selected)
    return { line, materials, picked: active || materials[0], active: !!active }
  })
}

export function onlyMaterial(material) {
  return { [material.slot]: material.item }
}

export function selectedMaterial(spec) {
  return spec?.selections?.structure || spec?.selections?.process || ''
}

/** 在工坊、装备和图鉴按相同方式显示辅材。 */
export function craftEffectLines(spec, t, te, productStats) {
  if (!spec) return []
  // 报价的成品属性已计入辅材，工具和没有成品报价的预览仍需列出辅材本身。
  const stats = Object.entries(spec.stats || {})
    .filter(([kind]) => productStats?.[kind] == null)
    .map(([kind, value]) => t(statKey(kind)) + ' +' + statValueText(kind, value))
  const effects = (spec.effects || []).map((effect) => {
    if (effect.kind === 'WEAR_GUARD') return t('games.homestead.buffKind.WEAR_GUARD') + ' −' + percentText(effect.bp)
    const phase = effect.target?.match(/_(PREP|MIX|MATURE|FINISH)$/)?.[1]
    return phase
      ? formatGearEffect(effect, t, te, () => t('games.homestead.remake.phases.' + phase))
      : formatGearEffect({ ...effect, target: 'ACTION' }, t, te, () => '')
  })
  return stats.concat(effects.filter(Boolean))
}
