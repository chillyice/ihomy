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
