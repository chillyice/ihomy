// 长卷各段共用同一把尺。坐标是建筑落脚点，各段画稿都在这里留出空地。
export const districts = [
  { key: 'grove', codes: ['LUMBER_YARD', 'HERB_SHED', 'STONE_SHOP', 'ACADEMY', 'WORKSHOP', 'DYE_WORKS', 'DRYING_YARD'] },
  { key: 'fields', codes: ['BARN', 'THRESHING_FLOOR', 'MILL_HOUSE', 'GRANARY', 'DAIRY_HOUSE', 'WELL'] },
  { key: 'quay', codes: ['FISH_POND', 'FISHERY_SHED', 'STOVE_HOUSE', 'WINE_CELLAR', 'TRADE_OFFICE', 'CONVERT_STAND'] },
  { key: 'forge', codes: ['ALCHEMY_LAB', 'SMITHY', 'SALVAGE_SHED', 'QUENCH_ROOM', 'TASK_DESK', 'VITALITY'] },
  { key: 'peaks', codes: ['QI', 'SPIRIT', 'ATTACK', 'MELEE', 'RANGED', 'MAGIC'] },
]
// 按两排中较长的一排分配画幅，保持建筑和摆件的点击区域不随分区宽度改变。
const pitch = 202
export const height = 368
export const width = districts.reduce((left, district) => {
  district.left = left
  district.width = Math.ceil(district.codes.length / 2) * pitch + 32
  return left + district.width
}, 0)

const yards = districts.flatMap(({ codes, left, width }, district) => {
  const upper = Math.ceil(codes.length / 2)
  return codes.map((code, i) => {
    const top = i < upper
    const columns = top ? upper : codes.length - upper
    const offset = (width - columns * pitch) / 2
    return {
      code,
      district,
      x: left + offset + ((i % upper) + 0.5) * pitch + (top ? -14 : 14),
      y: top ? 140 : 275,
    }
  })
})

// 摆件按工种归入场地。未编排的新场地仍能从寻址和文字清单进入。
export function locateSites(rows) {
  const byCode = new Map(rows.map((row) => [row.code, row]))
  const decor = new Map(rows.filter((row) => row.group === 'DECOR').map((row) => [row.skill, row]))
  return yards.flatMap((point) => {
    const row = byCode.get(point.code)
    return row ? [{ ...point, row, decor: row.skill ? decor.get(row.skill) : null }] : []
  })
}
