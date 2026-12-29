import { segOverlap } from '@/utils/floorPlanGeom'
import { signedArea, polysOverlap } from './floorPlanCanvasUtil'
import { distance, validOutline } from './roomDraft'
import { editPreview, outlineOf, roundCoord, strandedFurniture, wallLinks } from './planEdit'

const same = (a, b) => distance(a, b) < 0.001
const normal = (a, b, p) => (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)

// 对方墙更长时只移动真正共用的一段。切口两侧保留老墙，不把整间房平移，
// 也不会让仅在角上相遇的第三间房跟随。此函数只生成预览，不修改任何原顶点。
function followSections(before, after, neighbor) {
  const vertices = new Map(),
    slots = new Map()
  const pin = (i, p) => {
    if (vertices.has(i) && !same(vertices.get(i), p)) return false
    vertices.set(i, p)
    return true
  }
  for (let i = 0; i < before.length; i++) {
    const j = (i + 1) % before.length
    const a = before[i],
      b = before[j],
      u = after[i],
      v = after[j]
    if (Math.abs(normal(a, b, u)) + Math.abs(normal(a, b, v)) < 1e-6) continue
    const at = (p) => {
      const t = distance(p, a) / distance(a, b)
      return { x: roundCoord(u.x + (v.x - u.x) * t), y: roundCoord(u.y + (v.y - u.y) * t) }
    }
    for (let k = 0; k < neighbor.length; k++) {
      const l = (k + 1) % neighbor.length
      const c = neighbor[k],
        d = neighbor[l]
      const overlap = segOverlap(a, b, c, d)
      if (!overlap) continue
      const [left, right] = [overlap.s, overlap.t].sort((x, y) => distance(x, c) - distance(y, c))
      // 一段跨多个原墙段的情况，避免按枚举顺序覆盖上一次插入。
      if (slots.has(k)) return null
      const extra = []
      const start = at(left),
        end = at(right)
      if (same(left, c)) {
        if (!pin(k, start)) return null
      } else if (!same(left, start)) extra.push(left, start)
      if (same(right, d)) {
        if (!pin(l, end)) return null
      } else if (!same(right, end)) extra.push(end, right)
      slots.set(k, extra)
    }
  }
  if (!slots.size) return neighbor
  const projected = neighbor.flatMap((p, i) => [vertices.get(i) ?? p, ...(slots.get(i) ?? [])])
  if (!validOutline(projected) || signedArea(projected) * signedArea(neighbor) <= 0) return null
  return projected
}

export function junctionOptions(rooms, source, after, normalOnly, furnitures) {
  const before = outlineOf(source)
  if (before.length !== after.length) return null
  const linked = editPreview(rooms, source, after, false, false, normalOnly)
  const alone = editPreview(rooms, source, after, true, false, normalOnly)
  if (!alone.review.length) return null
  const indices = before.flatMap((p, i) => (distance(p, after[i]) > 1e-7 ? [i] : []))
  const { partial } = wallLinks(rooms, source, indices)
  const partialIds = new Set()
  for (const other of partial) {
    if (linked.changes.some((c) => c.id === other.id)) continue
    const poly = outlineOf(other)
    const result = followSections(before, after, poly)
    if (result === poly) continue
    if (!result) {
      linked.valid = false
      continue
    }
    partialIds.add(other.id)
    linked.changes.push({ id: other.id, name: other.name, before: poly, after: result })
  }
  if (linked.changes.length === 1 && linked.valid) return null
  const changes = new Map(linked.changes.map((c) => [c.id, c]))
  const overlap = new Set()
  if (linked.valid) {
    for (const c of linked.changes)
      for (const r of rooms) {
        if (r.id !== c.id && polysOverlap(c.after, changes.get(r.id)?.after ?? outlineOf(r))) overlap.add(r.name)
      }
    linked.overlap = [...overlap]
    linked.detached = partial.filter((r) => !changes.has(r.id) && alone.detached.includes(r.name)).map((r) => r.name)
  }
  for (const value of [alone, linked]) {
    value.blocked = strandedFurniture(value.changes, furnitures)
  }
  return { alone, linked, partial: partialIds.size > 0, sourceId: source.id }
}
