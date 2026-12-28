import { samePt, segOverlap, projectToSegment, segsIntersect } from '@/utils/floorPlanGeom'
import { parseGeom, polyArea, polysOverlap, insideOrOn, rectCorners, signedArea } from './floorPlanCanvasUtil'
import { distance, validOutline, resizeEdge, moveMatchingCorners } from './roomDraft'

export const roundCoord = (v) => Math.round(v * 1e6) / 1e6
export const outlineOf = (r) => r.poly ?? parseGeom(r.geometry)
const asPoint = ({ x, y }) => ({ x: roundCoord(x), y: roundCoord(y) })
const exact = (a, b) => samePt(a, b, 0.001)
const pair = (a, b, c, d) => (exact(a, c) && exact(b, d)) || (exact(a, d) && exact(b, c))

// A wall is shared only if both endpoints match. A T junction requires an explicit
// split before the branches may follow, even when one corner happens to coincide.
export function wallLinks(rooms, source, indices, onlyEdges = null) {
  const links = [],
    partial = new Set(),
    whole = new Set(),
    p = outlineOf(source)
  const interested = new Set(indices)
  const pending = []
  for (let i = 0; i < p.length; i++) {
    const j = (i + 1) % p.length
    if (onlyEdges ? !onlyEdges.has(i) : !interested.has(i) && !interested.has(j)) continue
    const candidates = []
    for (const room of rooms) {
      if (room.id === source.id) continue
      const poly = outlineOf(room)
      for (let k = 0; k < poly.length; k++) {
        const l = (k + 1) % poly.length
        if (pair(p[i], p[j], poly[k], poly[l])) {
          candidates.push({ room, poly, k, l })
        } else if (segOverlap(p[i], p[j], poly[k], poly[l])) partial.add(room)
      }
    }
    if (candidates.length > 1) {
      candidates.forEach(({ room }) => partial.add(room))
      continue
    }
    for (const { room, poly, k, l } of candidates) {
      whole.add(room)
      for (const at of [i, j]) {
        if (!interested.has(at)) continue
        const idx = exact(p[at], poly[k]) ? k : l
        pending.push({ room, idx, at, original: { ...poly[idx] }, start: { ...p[at] } })
      }
    }
  }
  for (const link of pending) {
    if (partial.has(link.room) || links.some((l) => l.room === link.room && l.idx === link.idx)) continue
    links.push(link)
  }
  return { links, partial: [...partial], whole: [...whole] }
}

export function translatedEdge(a, b, delta) {
  const len = distance(a, b)
  if (len < 0.01) return [a, b]
  const nx = (a.y - b.y) / len,
    ny = (b.x - a.x) / len
  const offset = delta.x * nx + delta.y * ny
  return [a, b].map((p) => asPoint({ x: p.x + nx * offset, y: p.y + ny * offset }))
}
export function resizeOutline(poly, i, metres, scale, fixed) {
  const moves = resizeEdge(poly, i, metres * scale, fixed)
  if (!moves.length) return []
  return moveMatchingCorners(poly, moves).map(asPoint)
}
export function adjustVertex(poly, i, remove, at = 0.5) {
  const next = poly.slice()
  if (remove) {
    if (poly.length <= 3) return []
    next.splice(i, 1)
  } else {
    if (!(at > 0 && at < 1)) return []
    const a = poly[i],
      b = poly[(i + 1) % poly.length]
    next.splice(i + 1, 0, asPoint({ x: a.x + (b.x - a.x) * at, y: a.y + (b.y - a.y) * at }))
  }
  return next
}
export function editPreview(rooms, source, after, detach = false, moving = false) {
  const before = outlineOf(source)
  const sameCount = after.length === before.length
  const indices = before.flatMap((p, i) => (!sameCount || distance(p, after[i]) > 1e-7 ? [i] : []))
  const changes = [{ id: source.id, name: source.name, before, after }]
  // An inserted or removed point only changes the adjacent segments. The
  // opposite side of the room does not need to be detached or reviewed.
  const changedEdges = sameCount
    ? null
    : new Set(
        indices.filter((i) => !after.some((p, j) => pair(before[i], before[(i + 1) % before.length], p, after[(j + 1) % after.length]))),
      )
  const { partial, whole, links } = wallLinks(rooms, source, indices, changedEdges)
  const review = new Set(partial)
  if (detach || moving || !sameCount) whole.forEach((r) => review.add(r))
  else
    for (const { room, idx, at } of links) {
      let entry = changes.find((c) => c.id === room.id)
      if (!entry) {
        const original = outlineOf(room)
        entry = { id: room.id, name: room.name, before: original, after: original.slice() }
        changes.push(entry)
      }
      entry.after[idx] = { ...after[at] }
    }
  if (changes.length > 2) changes.slice(1).forEach((c) => review.add(rooms.find((r) => r.id === c.id)))
  const overlap = new Set()
  const valid = changes.every((c) => validOutline(c.after) && signedArea(c.after) * signedArea(c.before) > 0)
  if (valid)
    for (const ch of changes)
      for (const r of rooms) {
        if (r.id === ch.id) continue
        const other = changes.find((c) => c.id === r.id)
        if (polysOverlap(ch.after, other?.after ?? outlineOf(r))) overlap.add(r.name)
      }
  const detached = [...review].filter((r) => !changes.some((c) => c.id === r.id)).map((r) => r.name)
  return { changes, valid, review: [...review].map((r) => r.name), detached, overlap: [...overlap], changed: indices.length > 0 }
}

export function areaM(poly, scale) {
  return (polyArea(poly) / scale ** 2).toFixed(2)
}
export function placed(box) {
  return !!box && [box.x, box.y, box.w, box.h].every(Number.isFinite) && box.w > 0 && box.h > 0
}
export const centerOf = (f) => ({ x: f.x + f.w / 2, y: f.y + f.h / 2 })
export function furnitureRect(center, w, h) {
  return { x: roundCoord(center.x - w / 2), y: roundCoord(center.y - h / 2), w: roundCoord(w), h: roundCoord(h) }
}
// Four corners can all be inside while an edge crosses a notch. Inspect each
// edge span separated by a boundary vertex, including corners lying on a wall.
export function fitsRoom(box, poly) {
  if (!placed(box) || poly.length < 3) return false
  const corners = rectCorners(box)
  return corners.every((a, i) => {
    const b = corners[(i + 1) % 4]
    if (!insideOrOn(a, poly)) return false
    const stops = [a, b]
    for (let j = 0; j < poly.length; j++) {
      if (segsIntersect(a, b, poly[j], poly[(j + 1) % poly.length])) return false
      if (projectToSegment(poly[j], a, b).dist < 1e-7) stops.push(poly[j])
    }
    stops.sort((p, q) => distance(a, p) - distance(a, q))
    return stops.slice(1).every((p, k) => insideOrOn({ x: (p.x + stops[k].x) / 2, y: (p.y + stops[k].y) / 2 }, poly))
  })
}
export function placeInRoom(box, rooms, preferred) {
  const center = centerOf(box)
  const options = rooms.filter((r) => insideOrOn(center, outlineOf(r)))
  const room = options.find((r) => String(r.id) === String(preferred)) ?? (options.length === 1 ? options[0] : null)
  return { options, room, valid: !!room && fitsRoom(box, outlineOf(room)) }
}
// 对齐 family_furniture 的 DECIMAL(12,2)，贴墙时向房内取可存的相邻坐标。
// 先按未取整的中心判断归属，不能因取整把房外家具塞进任一房间。
export function projectFurniture(input, rooms, preferred) {
  const { options, room } = placeInRoom(input, rooms, preferred)
  const pixels = (n) => (Math.sign(n) * Math.round((Math.abs(n) + Number.EPSILON) * 100)) / 100
  const { x, y, w, h } = input
  const box = { x: pixels(x), y: pixels(y), w: pixels(w), h: pixels(h) }
  if (!room) return { box, options, room, valid: false }
  const outline = outlineOf(room)
  const dx = x - box.x,
    dy = y - box.y
  const otherX = pixels(box.x + Math.sign(dx) * 0.01)
  const otherY = pixels(box.y + Math.sign(dy) * 0.01)
  const candidates = [box]
  if (dx) candidates.push({ ...box, x: otherX })
  if (dy) candidates.push({ ...box, y: otherY })
  if (dx && dy) candidates.push({ ...box, x: otherX, y: otherY })
  const offset = (b) => Math.hypot(b.x - x, b.y - y)
  const chosen = candidates.sort((a, b) => offset(a) - offset(b)).find((b) => fitsRoom(b, outline))
  return { box: chosen || box, options, room, valid: !!chosen }
}

export function nearestWall(box, poly) {
  const options = []
  for (let i = 0; i < poly.length; i++) {
    const a = poly[i],
      b = poly[(i + 1) % poly.length]
    for (const key of ['x', 'y']) {
      if (Math.abs(a[key] - b[key]) > 0.001) continue
      const other = key === 'x' ? 'y' : 'x'
      if (Math.max(a[other], b[other]) <= box[other] || Math.min(a[other], b[other]) >= box[other] + (other === 'x' ? box.w : box.h))
        continue
      for (const off of [0, key === 'x' ? box.w : box.h]) {
        const target = { ...box, [key]: a[key] - off }
        if (fitsRoom(target, poly)) options.push({ target, distance: Math.abs(box[key] - target[key]) })
      }
    }
  }
  return options.sort((a, b) => a.distance - b.distance)[0]
}
