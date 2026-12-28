import { detectBoundary, samePt } from '@/utils/floorPlanGeom'
import { polyArea } from './floorPlanCanvasUtil'

export const distance = (a, b) => Math.hypot(a.x - b.x, a.y - b.y)

// Screen-space tolerances keep snapping consistent across zoom levels.
export function draftPoint(raw, points, rooms, zoom, snap) {
  const radius = 10 / zoom
  const first = points[0]
  if (points.length >= 3 && distance(first, raw) <= radius) return first
  if (!snap) return raw
  const wall = detectBoundary(rooms, raw, { th: radius })
  if (wall) return { x: wall.point.x, y: wall.point.y }
  const prev = points.at(-1)
  if (!prev) return raw
  const dx = Math.abs(prev.x - raw.x),
    dy = Math.abs(prev.y - raw.y)
  if (dx < dy && dx < radius) return { x: prev.x, y: raw.y }
  if (dy < dx && dy < radius) return { x: raw.x, y: prev.y }
  return raw
}

const cross = (a, b, c) => (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
function intersects(a, b, c, d) {
  for (const axis of ['x', 'y']) {
    if (Math.max(a[axis], b[axis]) < Math.min(c[axis], d[axis]) || Math.max(c[axis], d[axis]) < Math.min(a[axis], b[axis])) return false
  }
  return cross(a, b, c) * cross(a, b, d) <= 0 && cross(c, d, a) * cross(c, d, b) <= 0
}

export function validOutline(points) {
  if (!Array.isArray(points) || points.some((p) => !Number.isFinite(p?.x) || !Number.isFinite(p?.y))) return false
  const n = points.length
  if (n < 3 || !(polyArea(points) > 0.01)) return false
  for (let i = 0; i < n; i++) {
    const a = points[i],
      b = points[(i + 1) % n],
      c = points[(i + 2) % n]
    if (distance(a, b) < 0.01) return false
    if (Math.abs(cross(a, b, c)) < 1e-8 && (a.x - b.x) * (c.x - b.x) + (a.y - b.y) * (c.y - b.y) > 0) return false
    for (let j = i + 2; j < n; j++) {
      if (i === 0 && j === n - 1) continue
      if (intersects(a, b, points[j], points[(j + 1) % n])) return false
    }
  }
  return true
}

// Coordinates in metres relative to the bounding box's top-left corner.
export function roomTemplate(w, h, cutW = 0, cutH = 0) {
  if (![w, h, cutW, cutH].every(Number.isFinite) || w <= 0 || h <= 0 || cutW < 0 || cutH < 0 || cutW >= w || cutH >= h || !!cutW !== !!cutH)
    return []
  const corners = cutW
    ? [
        [0, 0],
        [w - cutW, 0],
        [w - cutW, cutH],
        [w, cutH],
        [w, h],
        [0, h],
      ]
    : [
        [0, 0],
        [w, 0],
        [w, h],
        [0, h],
      ]
  return corners.map(([x, y]) => ({ x, y }))
}
export function placeTemplate(points, origin, scale) {
  return points.map((p) => ({ x: origin.x + p.x * scale, y: origin.y + p.y * scale }))
}

// A rectangle retains both right angles at the end of an edited wall.
// Other outlines retain their individual endpoint editing behaviour.
export function isRectangle(poly) {
  if (poly.length !== 4) return false
  return poly.every((p, i) => {
    const a = poly[(i + 3) % 4],
      b = poly[(i + 1) % 4]
    const len = distance(a, p) * distance(b, p)
    return len > 0 && Math.abs((a.x - p.x) * (b.x - p.x) + (a.y - p.y) * (b.y - p.y)) <= 1e-8 * len
  })
}

export function resizeEdge(poly, index, length) {
  const a = poly[index],
    b = poly[(index + 1) % poly.length]
  const len = distance(a, b)
  if (!Number.isFinite(length) || length <= 0 || !len) return []
  const factor = length / len - 1
  const dx = (b.x - a.x) * factor,
    dy = (b.y - a.y) * factor
  const ends = isRectangle(poly) ? [b, poly[(index + 2) % poly.length]] : [b]
  return ends.map((from) => ({ from, to: { x: from.x + dx, y: from.y + dy } }))
}

export function moveMatchingCorners(poly, moves) {
  return poly.map((p) => (moves.find(({ from }) => from === p) ?? moves.find(({ from }) => samePt(from, p)))?.to ?? p)
}
