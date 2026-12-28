import { parseGeom, labelPoint, pts } from './floorPlanCanvasUtil'
import { placed } from './planEdit'
import { locateInPlan } from './itemLocation'

/** 暖居预览与主画布共用室内标签和定位规则。组件只在展示大卡片时加载。 */
export function previewPlan(fp, hits) {
  const rooms = (fp.rooms || []).map((r) => ({ ...r, poly: parseGeom(r.geometry) })).filter((r) => r.poly.length >= 3)
  const roomPts = rooms.map((r) => {
    const xs = r.poly.map((p) => p.x),
      ys = r.poly.map((p) => p.y)
    return {
      id: r.id,
      name: r.name,
      points: pts(r.poly),
      ...labelPoint(r.poly, Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)),
    }
  })
  const furnitures = (fp.furnitures || []).filter(placed)
  const byRoom = Object.fromEntries(rooms.map((r) => [r.id, r]))
  const byCabinet = Object.fromEntries((fp.furnitures || []).map((f) => [f.id, f]))
  const items = (fp.items || [])
    .filter((it) => !hits.length || hits.includes(it.id))
    .flatMap((it) => {
      const point = locateInPlan(it, byRoom, byCabinet)
      return point.level === 'point' ? [{ id: it.id, name: it.name, ax: point.x, ay: point.y }] : []
    })
  return { rooms, roomPts, furnitures, items }
}
