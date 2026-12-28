import { insideOrOn, rectCorners, edgeLenM, roomFromPoly } from './floorPlanCanvasUtil'

// Text is drawn in screen pixels. Leave its world-space location independent of
// the label position used for finding a room or placing a pin.
const advance = (ch) => (/^[\u0020-\u007e]$/.test(ch) ? 0.62 : 1)
function fitText(name, available, size) {
  const all = Array.from(name || '')
  if (available < size * 1.1 || !all.length) return null
  let units = 0
  const letters = []
  for (const ch of all) {
    const next = units + advance(ch)
    if (next * size > available) {
      while (letters.length && (units + 1) * size > available) units -= advance(letters.pop())
      if (!letters.length) return null
      return { text: letters.join('') + '…', width: (units + 1) * size }
    }
    units = next
    letters.push(ch)
  }
  return { text: name, width: units * size }
}
export const furnitureLabel = (f, k) => (f.h * k >= 15 ? fitText(f.name, f.w * k - 4, 11)?.text : null)
const cross = (a, b) => a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y
const positions = [
  [0, 0],
  [0, 1],
  [0, -1],
  [-1, 0],
  [1, 0],
  [-1, 1],
  [1, -1],
  [-1, -1],
  [1, 1],
  [0, 0.5],
  [0, -0.5],
  [-0.5, 0],
  [0.5, 0],
  [-1, 0.5],
  [1, 0.5],
  [-1, -0.5],
  [1, -0.5],
  [-0.5, 1],
  [0.5, 1],
  [-0.5, -1],
  [0.5, -1],
]
export function roomCaption(r, zoom, boxes, showDimensions) {
  if (!r.name || r.poly.length < 3 || zoom <= 0) return null
  const { minX, minY, maxX, maxY } = r
  const width = (maxX - minX) * zoom,
    height = (maxY - minY) * zoom
  const fit = fitText(r.name, width - 12, 13)
  if (!fit || height < 20) return null
  const pad = showDimensions ? 6 : 3
  const dimensions = showDimensions ? r.mids.map((p) => ({ x: p.x - 16 / zoom, y: p.y - 21 / zoom, w: 32 / zoom, h: 21 / zoom })) : []
  for (const area of [true, false]) {
    const w = Math.max(area ? 51 : 0, fit.width) + 6,
      h = area ? 35 : 18
    if (width < w + 2 * pad || height < h + 2 * pad) continue
    const dx = (width - w - 2 * pad) / 2 / zoom,
      dy = (height - h - 2 * pad) / 2 / zoom
    for (const [a, b] of positions) {
      const x = a || b ? (minX + maxX) / 2 + dx * a : r.cx
      const y = a || b ? (minY + maxY) / 2 + dy * b : r.cy
      const rect = { x: x - (w * 0.5) / zoom, y: y - (h * 0.5) / zoom, w: w / zoom, h: h / zoom }
      if (boxes.some((f) => cross(rect, f)) || dimensions.some((d) => cross(rect, d))) continue
      if (!rectCorners(rect).every((p) => insideOrOn(p, r.poly)) || !insideOrOn({ x, y }, r.poly)) continue
      return { x, y, text: fit.text, area }
    }
  }
  return null
}

/** 只画实际会提交的轮廓。共墙的尺寸只标一次，当前输入的边优先。 */
export function measurePreview(changes, selection, scale, zoom) {
  const rooms = new Map()
  const dimensions = []
  let fixed = null,
    insertion = null,
    removed = null
  for (const change of changes) {
    if (change.insertion) {
      insertion = change.insertion
      continue
    }
    if (change.removed) removed = change.removed
    const r = roomFromPoly(change, change.after)
    rooms.set(r.id, r)
    for (const [index, mid] of r.mids.entries()) {
      const active = !change.removed && r.id === selection?.id && index === selection.index
      if (active) fixed = r.poly[change.fixed === 'end' ? mid.b : index]
      if (!active && Math.min(r.maxX - r.minX, r.maxY - r.minY) * zoom < 74) continue
      const { x, y } = mid
      const value = edgeLenM(r, index, scale)
      dimensions.push({ id: String(r.id) + '-' + index, x, y, value, active, width: (value.length + 2) * 7.5 + 12 })
    }
  }
  const labels = []
  for (const mark of dimensions.sort((a, b) => Number(b.active) - Number(a.active))) {
    if (
      labels.some((other) => Math.abs(mark.x - other.x) * zoom < (mark.width + other.width) / 2 && Math.abs(mark.y - other.y) * zoom < 25)
    )
      continue
    labels.push(mark)
  }
  return { rooms, labels, fixed, insertion, removed }
}
