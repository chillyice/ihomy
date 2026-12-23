/**
 * 采集工作按地区归组(content/homestead/zones.json 每门采集技能每阶一个地区)。
 * 同阶的单采工作、特产与地区动作合成一块,地区动作排在最后(在这个地区扫一片,每种材料独立判定并保底至少一件)。
 * 阶位口径与后端 HomesteadTier 一致:地区动作的等级就是该阶起点,高过最后一区起点的精修工作仍算最后一区。
 */

/** 把一组采集动作排成地区块:按地区等级升序,块内按工作等级,地区动作永远在最后 */
export function buildRegions(rows) {
  const zones = (rows || []).filter((row) => row.zone).sort((a, b) => (Number(a.level) || 0) - (Number(b.level) || 0))
  if (!zones.length) return []
  const groups = zones.map((zone) => ({
    key: zone.code,
    skill: zone.skill,
    tier: Number(zone.tier ?? zone.zoneTier) || 0,
    level: zone.level,
    name: zone.name,
    locked: zone.state === 'LOCKED',
    zone,
    rows: [],
  }))
  const starts = groups.map((group) => Number(group.level) || 1)
  for (const item of rows) {
    if (item.zone) continue
    // 落在「起点不高于自己等级」的最后一个地区
    let index = 0
    starts.forEach((from, i) => {
      if (Number(item.level) >= from) index = i
    })
    groups[index].rows.push(item)
  }
  for (const group of groups) group.rows.sort((a, b) => a.level - b.level)
  return groups
}

// 服务端以整数 ppm 掷点。保留四位小数，避免把小概率显示成 0%。
export function essencePercent(ppm, essenceBp = 0) {
  const scaled = Math.floor(((Number(ppm) || 0) * (10000 + Math.min(5000, Math.max(0, Number(essenceBp) || 0)))) / 10000)
  return Math.min(1000000, scaled) / 10000
}
