import { pointInPoly } from '@/utils/floorPlanGeom'
import { fmtM, rectCorners, polyArea } from './floorPlanCanvasUtil'

// 只在按下时做完整命中测试，移动阶段沿用已确认的对象，不跟随 SVG 的绘制顺序换目标。
export function overlappingObjects(kind, point, rooms, furniture, scale = 100) {
  const box = kind === 'furn'
  const { x, y } = point
  const hits = box
    ? furniture.filter((f) => x >= f.x && y >= f.y && x <= f.x + f.w && y <= f.y + f.h)
    : rooms.filter((r) => pointInPoly(point, r.poly))
  if (hits.length < 2) return null
  let extent = 1
  const options = hits.map((it) => {
    const poly = box ? rectCorners(it) : it.poly
    for (const p of poly) extent = Math.max(extent, Math.abs(p.x - x), Math.abs(p.y - y))
    const roomName = box && rooms.find((r) => r.id === it.roomId)?.name
    const size = box ? fmtM(it.w, scale) + ' × ' + fmtM(it.h, scale) + ' m' : (polyArea(poly) / (scale || 100) ** 2).toFixed(2) + ' m²'
    const hint = [roomName, size, it.note?.trim().slice(0, 40), '#' + it.id].filter(Boolean).join(' · ')
    return { kind, id: it.id, name: it.name, hint, poly, point }
  })
  return { origin: point, k: 52 / extent, options }
}
