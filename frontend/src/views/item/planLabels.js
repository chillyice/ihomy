import { edgeLenM, roomFromPoly, signedArea } from './floorPlanCanvasUtil'
import { fitsRoom } from './planEdit'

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
  [0, 0.3],
  [0, -0.3],
  [-0.3, 0],
  [0.3, 0],
  [0, 0.6],
  [0, -0.6],
  [0, 0.78],
  [0, -0.78],
  [-0.6, 0],
  [0.6, 0],
  [0.42, 0.5],
  [-0.42, 0.5],
  [0.42, -0.5],
  [-0.42, -0.5],
  [0.7, 0.35],
  [-0.7, 0.35],
  [0.7, -0.35],
  [-0.7, -0.35],
  [0.25, 0.86],
  [0.25, -0.86],
  [-0.25, 0.86],
  [-0.25, -0.86],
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
// 分配实际显示的墙长。编辑短边时将数字移开，用引线指回边的中点。
// 与指针悬停无关，避免移动鼠标时反复计算和更换标注位置。
export function wallLabels(rooms, selection, scale, view, wrap, preview) {
  const { k } = view
  const byRoom = new Map(),
    boxes = []
  const result = { byRoom, boxes }
  const picked = selection?.kind !== 'furn' ? selection?.id : null
  if (k <= 0 || (!selection && wrap.w < 480 && rooms.length > 2)) return result
  const visible = (x, y, w) => {
    const sx = view.tx + x * k,
      sy = view.ty + y * k
    return sx > w / 2 && sx < wrap.w - w / 2 && sy > 9 && sy < wrap.h - 9
  }
  for (const entry of preview.labels) boxes.push({ x: entry.x - entry.width / (2 * k), y: entry.y - 25 / k, w: entry.width / k, h: 22 / k })
  const visited = new Set()
  const key = (p) => Math.round(p.x * 1000) + ',' + Math.round(p.y * 1000)
  for (const r of rooms) {
    if ((picked != null && picked !== r.id) || preview.rooms.has(r.id)) continue
    const direction = signedArea(r.poly) >= 0 ? 1 : -1
    const order = r.mids.map((_, i) => i)
    if (picked === r.id && selection?.kind === 'edge' && order.includes(selection.index)) {
      order.unshift(...order.splice(selection.index, 1))
    }
    const items = []
    byRoom.set(r.id, items)
    for (const i of order) {
      const m = r.mids[i],
        a = r.poly[i],
        b = r.poly[m.b]
      const sig = [key(a), key(b)].sort().join('/')
      if (visited.has(sig)) continue
      visited.add(sig)
      const width = edgeLenM(r, i, scale).length * 7.5 + 5
      const length = Math.hypot(b.x - a.x, b.y - a.y)
      if (!length) continue
      const nx = ((b.y - a.y) * direction) / length,
        ny = ((a.x - b.x) * direction) / length
      const active = picked === r.id && selection.kind === 'edge' && selection.index === i
      const short = length * k < width + 12
      if (short && picked == null && rooms.length > 2) continue
      const room = 10 + (Math.abs(nx) * width) / 2
      const offsets = short ? [] : [[0, -14]]
      if (short || picked === r.id) for (const d of [room + 4, -room - 4, room + 24, -room - 24]) offsets.push([nx * d, ny * d])
      for (const [x, y] of offsets) {
        const atX = m.x + x / k,
          atY = m.y + y / k
        if (!visible(atX, atY, width)) continue
        const rect = { x: atX - width / (2 * k), y: atY - 9 / k, w: width / k, h: 18 / k }
        if (!active && boxes.some((b) => cross(rect, b))) continue
        boxes.push(rect)
        items.push({ m, index: i, x, y, leader: short || x !== 0 || y !== -14 })
        break
      }
    }
  }
  return result
}

export function roomCaption(r, zoom, boxes, showDimensions, wallBoxes = null) {
  if (!r.name || r.poly.length < 3 || zoom <= 0) return null
  const { minX, minY, maxX, maxY } = r
  const width = (maxX - minX) * zoom,
    height = (maxY - minY) * zoom
  const pad = showDimensions ? 6 : 3
  const fit = fitText(r.name, Math.min(156, width - 6 - 2 * pad), 13)
  if (!fit || height < 20) return null
  const dimensions =
    wallBoxes ?? (showDimensions ? r.mids.map((p) => ({ x: p.x - 16 / zoom, y: p.y - 21 / zoom, w: 32 / zoom, h: 21 / zoom })) : [])
  // A full name can fit between the walls but collide with both side dimensions.
  // Reserve the inner half of each dimension badge before dropping the label.
  const compact = showDimensions && fit.width + 42 > width ? fitText(r.name, width - 42, 13) : null
  return place(fit) ?? (compact && compact.width < fit.width ? place(compact) : null)
  function place(fit) {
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
        if (!fitsRoom(rect, r.poly)) continue
        return { x, y, text: fit.text, area, w, h }
      }
    }
    return null
  }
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
