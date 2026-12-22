// 长卷各段共用同一把尺。坐标是建筑落脚点，各段画稿都在这里留出空地。
export const districts = [
  { key: 'grove', codes: ['LUMBER_YARD', 'HERB_SHED', 'STONE_SHOP', 'ACADEMY', 'WORKSHOP', 'DYE_WORKS', 'DRYING_YARD'] },
  { key: 'fields', codes: ['BARN', 'THRESHING_FLOOR', 'MILL_HOUSE', 'GRANARY', 'DAIRY_HOUSE', 'WELL'] },
  { key: 'quay', codes: ['FISH_POND', 'FISHERY_SHED', 'STOVE_HOUSE', 'WINE_CELLAR', 'TRADE_OFFICE', 'CONVERT_STAND'] },
  { key: 'forge', codes: ['ALCHEMY_LAB', 'SMITHY', 'SALVAGE_SHED', 'QUENCH_ROOM', 'TASK_DESK', 'VITALITY'] },
  { key: 'peaks', codes: ['QI', 'SPIRIT', 'ATTACK', 'MELEE', 'RANGED', 'MAGIC'] },
]
export const span = 840
export const height = 432
export const yards = districts.flatMap((district, index) =>
  district.codes.map((code, i) => {
    const upper = district.codes.length - 3
    return {
      code,
      district: index,
      x: index * span + (i < upper ? 106 + i * (upper === 4 ? 210 : 260) : 206 + (i - upper) * 260),
      y: i < upper ? 182 : 327,
    }
  }),
)

// 摆件按工种归入场地。未编排的新场地仍能从寻址和文字清单进入。
export function locateSites(rows) {
  const byCode = new Map(rows.map((row) => [row.code, row]))
  const decor = new Map(rows.filter((row) => row.group === 'DECOR').map((row) => [row.skill, row]))
  return yards.flatMap((point) => {
    const row = byCode.get(point.code)
    return row ? [{ ...point, row, decor: row.skill ? decor.get(row.skill) : null }] : []
  })
}
