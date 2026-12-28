import { samePt } from '@/utils/floorPlanGeom'

export function copyOutline(points) {
  if (!Array.isArray(points) || !points.length || points.some((p) => !Number.isFinite(p?.x) || !Number.isFinite(p?.y))) return null
  return points.map(({ x, y }) => ({ x, y }))
}

// Touch has no preceding hover. Compare in screen pixels and keep the original
// offset from a corner so the wall does not jump to the centre of a fingertip.
export function roomHandleAt(rooms, point, zoom) {
  let best = null
  let nearest = 14 / zoom
  for (const room of rooms) {
    for (let i = 0; i < room.poly.length; i++) {
      for (const kind of ['vertex', 'edge']) {
        const anchor = kind === 'vertex' ? room.poly[i] : room.mids[i]
        const dist = Math.hypot(anchor.x - point.x, anchor.y - point.y)
        if (dist >= nearest) continue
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
  return furnitures.filter((f) => f.x != null && f.y != null && f.w != null && f.h != null).map((f) => ({ ...f }))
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
export function linkedCorners(rooms, source, indices) {
  const links = []
  const corners = [...new Set(indices)]
  for (const room of rooms) {
    if (room.id === source.id) continue
    room.poly.forEach((point, idx) => {
      const at = corners.find((i) => samePt(source.poly[i], point))
      if (at != null) links.push({ room, idx, at, original: { ...point }, start: { ...source.poly[at] } })
    })
  }
  return links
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
