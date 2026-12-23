import { trainingPlots } from './trainingPeak'
// Each district uses its own local map coordinates.
export const districts = [
  { key: 'grove', codes: ['ACADEMY', 'GRANARY', 'DRYING_YARD', 'WELL', 'TASK_DESK'] },
  { key: 'forge', codes: ['WORKSHOP', 'DYE_WORKS', 'ALCHEMY_LAB', 'SMITHY', 'QUENCH_ROOM', 'TRADE_OFFICE', 'STOVE_HOUSE', 'WINE_CELLAR'] },
  { key: 'fields', codes: ['LUMBER_YARD', 'HERB_SHED', 'BARN', 'THRESHING_FLOOR'] },
  { key: 'quay', codes: ['FISH_POND'] },
  { key: 'mine', codes: ['STONE_SHOP'] },
  { key: 'peaks', codes: Object.keys(trainingPlots) },
]
export const width = 960,
  height = 480
const yards = districts.flatMap(({ codes }, district) => {
  const upper = Math.ceil(codes.length / 2)
  return codes.map((code, i) => {
    const top = i < upper
    const columns = top ? upper : codes.length - upper
    return { code, district, x: (width * ((i % upper) + 0.5)) / columns + (top ? -12 : 12), y: codes.length === 1 ? 258 : top ? 182 : 377 }
  })
})
export function locateSites(rows) {
  const byCode = new Map(rows.map((row) => [row.code, row]))
  const decor = new Map(rows.filter((row) => row.group === 'DECOR').map((row) => [row.skill, row]))
  return yards.flatMap((point) => {
    const row = byCode.get(point.code)
    return row ? [{ ...point, row, decor: row.skill ? decor.get(row.skill) : null }] : []
  })
}
