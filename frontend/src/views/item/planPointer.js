import { wallLinks, placed } from './planEdit'
import { snapPoint, snapVertex } from './floorPlanCanvasUtil'

export function copyOutline(points) {
  if (!Array.isArray(points) || !points.length || points.some((p) => !Number.isFinite(p?.x) || !Number.isFinite(p?.y))) return null
  return points.map(({ x, y }) => ({ x, y }))
}

// Touch has no preceding hover. Compare in screen pixels and keep the original
// offset from a corner so the wall does not jump to the centre of a fingertip.
export function roomHandleAt(rooms, point, zoom, selectedId) {
  let best = null
  let nearest = 14 / zoom
  for (const room of rooms) {
    for (let i = 0; i < room.poly.length; i++) {
      for (const kind of ['vertex', 'edge']) {
        const anchor = kind === 'vertex' ? room.poly[i] : room.mids[i]
        const dist = Math.hypot(anchor.x - point.x, anchor.y - point.y)
        if (dist > nearest || (dist === nearest && (!best || room.id !== selectedId))) continue
        nearest = dist
        best = { room, kind, i }
      }
    }
  }
  return best
}

export function furnitureHandleAt(f, point, zoom) {
  // Keep the centre available for moving a small piece of furniture.
  const dx = (point.x - f.x) / f.w
  const dy = (point.y - f.y) / f.h
  const axis = (d, length, low, high) => {
    const pad = Math.min(0.28, 12 / (length * zoom))
    return Math.abs(d) <= pad ? low : Math.abs(d - 1) <= pad ? high : ''
  }
  return axis(dy, f.h, 'n', 's') + axis(dx, f.w, 'w', 'e')
}

export function placedCopies(furnitures) {
  return furnitures.filter(placed).map((f) => ({ ...f }))
}

export function moveContents(furnitures, roomId, originals, dx, dy) {
  for (const f of furnitures) {
    if (f.roomId !== roomId) continue
    const start = (originals[f.id] ??= { x: f.x, y: f.y, w: f.w, h: f.h })
    f.x = start.x + dx
    f.y = start.y + dy
  }
}

// A rectangular corner drag translates the other end of each perpendicular wall.
// Remember every affected junction once so Ctrl can detach it even during a drag.
export function cornerStart(poly, index) {
  const n = poly.length
  const prev = (index + n - 1) % n,
    next = (index + 1) % n
  const a = { ...poly[prev] },
    b = { ...poly[index] },
    c = { ...poly[next] }
  const horizontal = (p, q) => Math.abs(p.y - q.y) < 0.001
  const vertical = (p, q) => Math.abs(p.x - q.x) < 0.001
  const axis = horizontal(a, b) && vertical(b, c) ? 'y' : vertical(a, b) && horizontal(b, c) ? 'x' : null
  return { a, b, c, prev, next, axis, indices: axis ? [index, prev, next] : [index] }
}

// Always project from the pointer-down copy. Changing Ctrl mid-gesture must
// immediately put both adjacent points back, including already moved shared ends.
export function cornerDrag(d, raw, detach, vertices, threshold) {
  const { a, b, c, prev, next, axis } = d.origin
  const { poly } = d.room
  const guide = !detach && !axis && threshold > 0 ? snapVertex(a, c, raw.x, raw.y, threshold) : null
  const pos = { x: guide?.x ?? raw.x, y: guide?.y ?? raw.y }
  const held = d.heldVertex
  const target =
    detach || threshold <= 0
      ? null
      : held && Math.hypot(pos.x - held.x, pos.y - held.y) <= threshold * 1.5
        ? held
        : snapPoint(pos, vertices, threshold)
  d.heldVertex = target
  const point = target || pos
  if (axis) {
    const other = axis === 'x' ? 'y' : 'x'
    poly[prev] = detach ? { ...a } : { ...a, [axis]: a[axis] + point[axis] - b[axis] }
    poly[next] = detach ? { ...c } : { ...c, [other]: c[other] + point[other] - b[other] }
  }
  poly[d.idx] = point
  d.snapped = Boolean(target || guide?.snapped)
  return target ? { x1: pos.x, y1: pos.y, x2: target.x, y2: target.y } : null
}

export function linkedCorners(rooms, source, indices) {
  return wallLinks(rooms, source, indices).links
}

export function followCorners(d, detach) {
  const changed = new Set()
  const affected = new Set()
  for (const link of d.links) {
    const { room, idx, at, original, start } = link
    const p = d.room.poly[at]
    const move = !detach && (p.x !== start.x || p.y !== start.y)
    const next = move ? p : original
    if (move) changed.add(room)
    if (room.poly[idx].x === next.x && room.poly[idx].y === next.y) continue
    room.poly[idx] = { ...next }
    affected.add(room)
  }
  d.linkedRooms = [...changed]
  return affected
}
