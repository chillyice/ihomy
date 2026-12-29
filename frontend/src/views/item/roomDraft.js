import { detectBoundary, samePt, projectToSegment } from '@/utils/floorPlanGeom'
import { polyArea } from './floorPlanCanvasUtil'

export const distance = (a, b) => Math.hypot(a.x - b.x, a.y - b.y)

// 收集落点附近的可选目标。绘图时共墙只需一个坐标，选中时需要区分房间。
export function nearbySnaps(raw, rooms, zoom, touch = false, selecting = false) {
  const radius = (touch ? 18 : 12) / zoom
  const corners = [],
    edges = []
  for (const { id, name, poly } of rooms) {
    for (let i = 0; i < poly.length; i++) {
      const a = poly[i],
        b = poly[(i + 1) % poly.length]
      const dist = distance(raw, a)
      if (dist < radius) corners.push({ id, name, kind: 'vertex', index: i, point: { ...a }, dist })
      const hit = projectToSegment(raw, a, b)
      if (hit.dist < radius && distance(a, b) > 0.001) {
        edges.push({ id, name, kind: 'edge', index: i, point: hit.point, dist: hit.dist, at: distance(a, hit.point) / distance(a, b) })
      }
    }
  }
  const pool = (corners.length ? corners : edges).sort((a, b) => a.dist - b.dist)
  return selecting ? pool : pool.filter((c, i) => pool.findIndex((other) => distance(other.point, c.point) < 0.001) === i)
}

// 命中手柄的热区大于吸附半径。指针停在已对齐的墙边时，允许轻微抖动。
export const snapRadius = (zoom, touch) => (touch ? 12 : 7) / zoom

function heldWall(raw, rooms, previous, radius) {
  if (!previous?.room || !rooms.includes(previous.room)) return null
  const { poly } = previous.room
  const i = previous.edgeIdx
  const point =
    previous.kind === 'vertex' ? poly[previous.vertexIdx] : poly[i] && projectToSegment(raw, poly[i], poly[(i + 1) % poly.length]).point
  return point && distance(point, raw) <= 1.5 * radius ? { ...previous, point: { ...point } } : null
}

export function draftSnap(raw, points, rooms, zoom, snap, touch = false, previous = null, grid = 0) {
  const radius = snapRadius(zoom, touch)
  const first = points[0]
  // 即使临时关闭吸附，点中起点仍表示闭合。
  if (points.length >= 3 && distance(first, raw) <= (touch ? 18 : 12) / zoom) return { kind: 'close', point: first }
  if (!snap) return { point: raw }
  const wall = detectBoundary(rooms, raw, { th: radius + 1e-8 })
  const held = heldWall(raw, rooms, previous, radius)
  if (held && (held.kind === 'vertex' || wall?.kind !== 'vertex')) return held
  if (wall) return wall
  const prev = points.at(-1)
  if (prev) {
    const dx = Math.abs(prev.x - raw.x),
      dy = Math.abs(prev.y - raw.y)
    const axis = dx < dy ? 'x' : 'y'
    const limit = previous?.axis === axis ? 1.5 * radius : radius
    if (dx !== dy && Math.min(dx, dy) <= limit) return { kind: 'axis', axis, point: { ...raw, [axis]: prev[axis] } }
  }
  if (grid > 0) {
    const point = { x: Math.round(raw.x / grid) * grid, y: Math.round(raw.y / grid) * grid }
    const limit = Math.min(grid * 0.22, radius * 0.6)
    if (previous?.kind === 'grid' && distance(previous.point, raw) <= limit * 1.5) return previous
    if (distance(point, raw) <= limit) return { kind: 'grid', point }
  }
  return { point: raw }
}

export function draftPoint(raw, points, rooms, zoom, snap, touch = false) {
  return draftSnap(raw, points, rooms, zoom, snap, touch).point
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
export function roomTemplate(w, h, cutW = 0, cutH = 0, corner = 'ne') {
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
  if (!cutW) return corners.map(([x, y]) => ({ x, y }))
  return corners.map(([x, y]) => ({
    x: corner.endsWith('w') ? w - x : x,
    y: corner.startsWith('s') ? h - y : y,
  }))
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

export function resizeEdge(poly, index, length, fixed = 'start') {
  if (fixed === 'end') {
    const reverse = [...poly].reverse()
    return resizeEdge(reverse, (2 * poly.length - index - 2) % poly.length, length)
  }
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

// An unfinished line may be collinear, but must not reverse or cross any committed segment.
export function badSegment(points, p, closing = false) {
  const b = points.at(-1),
    a = points.at(-2)
  if (!b) return -1
  if (distance(p, b) < 0.01) return points.length - 1
  if (a && Math.abs(cross(a, b, p)) < 1e-8 && (a.x - b.x) * (p.x - b.x) + (a.y - b.y) * (p.y - b.y) > 0) return points.length - 2
  for (let i = closing ? 1 : 0; i < points.length - 2; i++) {
    if (intersects(points[i], points[i + 1], b, p)) return i
  }
  return -1
}

export function nextVertex(origin, metres, degrees, scale) {
  if (!origin || !Number.isFinite(metres) || metres <= 0 || !Number.isFinite(degrees)) return null
  const rad = (degrees * Math.PI) / 180
  return {
    x: origin.x + Math.round(Math.cos(rad) * metres * scale * 1e6) / 1e6,
    y: origin.y + Math.round(Math.sin(rad) * metres * scale * 1e6) / 1e6,
  }
}
