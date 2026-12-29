import { samePt, segOverlap, projectToSegment, segsIntersect } from '@/utils/floorPlanGeom'
import { parseGeom, polyArea, polysOverlap, insideOrOn, rectCorners, signedArea } from './floorPlanCanvasUtil'
import { distance, validOutline, resizeEdge, moveMatchingCorners } from './roomDraft'

// 只保留新快照里仍可见、能被定位的对象，不把删除或已失去权限的名称带回界面。
export function updatedLayoutObjects(before, after) {
  if (!before || !after || String(before.houseId) !== String(after.houseId) || before.floor !== after.floor) return []
  const changed = []
  function append(kind, old, rows, keys, drawn) {
    const previous = new Map((old ?? []).map((row) => [String(row.id), row]))
    for (const row of rows ?? []) {
      const value = previous.get(String(row.id))
      if ((!value || keys.some((k) => (row[k] ?? null) !== (value[k] ?? null))) && drawn(row)) {
        changed.push({ kind, id: row.id, name: row.name })
      }
    }
  }
  append('room', before.rooms, after.rooms, ['name', 'note', 'geometry', 'design'], (r) => outlineOf(r).length >= 3)
  append('furn', before.furnitures, after.furnitures, ['name', 'note', 'roomId', 'x', 'y', 'w', 'h', 'rotation', 'type'], placed)
  return changed
}

export const roundCoord = (v) => Math.round(v * 1e6) / 1e6
export const outlineOf = (r) => r.poly ?? parseGeom(r.geometry)
const asPoint = ({ x, y }) => ({ x: roundCoord(x), y: roundCoord(y) })
// 已保存的顶点可以比六位小数更精细，未编辑的轴必须逐字保留。否则单纯选中房间也会触发共墙调整。
const changedPoint = (old, next) => ({
  x: Math.abs(old.x - next.x) < 1e-8 ? old.x : roundCoord(next.x),
  y: Math.abs(old.y - next.y) < 1e-8 ? old.y : roundCoord(next.y),
})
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
        pending.push({ room, idx, at, wall: i, original: { ...poly[idx] }, start: { ...p[at] } })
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
  return [a, b].map((p) => changedPoint(p, { x: p.x + nx * offset, y: p.y + ny * offset }))
}
export function resizeOutline(poly, i, metres, scale, fixed) {
  const moves = resizeEdge(poly, i, metres * scale, fixed)
  if (!moves.length) return []
  return moveMatchingCorners(poly, moves).map((next, i) => changedPoint(poly[i], next))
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
export function editPreview(rooms, source, after, detach = false, moving = false, normalOnly = false) {
  const before = outlineOf(source)
  const sameCount = after.length === before.length
  const indices = before.flatMap((p, i) => (!sameCount || distance(p, after[i]) > 1e-7 ? [i] : []))
  const changes = [{ id: source.id, name: source.name, before, after }]
  // An inserted or removed point only changes the adjacent segments. The
  // opposite side of the room does not need to be detached or reviewed.
  // 输入矩形宽深时只有沿法线位移的墙需要带动邻房。平行方向端点滑动不能拉歪另一排房间。
  const changedEdges = sameCount
    ? normalOnly
      ? new Set(
          before.flatMap((p, i) => {
            const b = before[(i + 1) % before.length],
              q = after[i]
            return Math.abs((b.x - p.x) * (q.y - p.y) - (b.y - p.y) * (q.x - p.x)) > 1e-6 ? [i] : []
          }),
        )
      : null
    : new Set(
        indices.filter((i) => !after.some((p, j) => pair(before[i], before[(i + 1) % before.length], p, after[(j + 1) % after.length]))),
      )
  const { partial, whole, links } = wallLinks(rooms, source, indices, changedEdges)
  const review = new Set(partial)
  if (detach || moving || !sameCount) whole.forEach((r) => review.add(r))
  else
    for (const { room, idx, at, wall } of links) {
      let entry = changes.find((c) => c.id === room.id)
      if (!entry) {
        const original = outlineOf(room)
        entry = { id: room.id, name: room.name, before: original, after: original.slice() }
        changes.push(entry)
      }
      if (normalOnly) {
        const key = before[wall].x === before[(wall + 1) % before.length].x ? 'x' : 'y'
        entry.after[idx] = { ...entry.after[idx], [key]: after[at][key] }
      } else entry.after[idx] = { ...after[at] }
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

export function nearbyWalls(box, poly) {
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
        if (fitsRoom(target, poly)) options.push({ target, axis: key, distance: Math.abs(box[key] - target[key]) })
      }
    }
  }
  options.sort((a, b) => a.distance - b.distance)
  return options.filter((o, i) => options.findIndex((other) => other.axis === o.axis) === i)
}
export function nearestWall(box, poly) {
  return nearbyWalls(box, poly)[0]
}
export function furnitureOverlaps(box, rows) {
  if (!box.roomId || box.type === '地毯') return []
  return rows.filter(
    (other) =>
      other.roomId === box.roomId &&
      other.id !== box.id &&
      placed(other) &&
      other.type !== '地毯' &&
      Math.min(other.x + other.w, box.x + box.w) - Math.max(other.x, box.x) > 0.001 &&
      Math.min(other.y + other.h, box.y + box.h) - Math.max(other.y, box.y) > 0.001,
  )
}
export function rotatePlacement(draft) {
  return { ...draft, width: draft.depth, depth: draft.width, rotation: ((draft.rotation ?? 0) + 90) % 360 }
}

// 只对正交矩形开放整间宽深。优先固定没有邻房的一端，另一侧按共墙关系联动。
export function rectangleFrame(room, rooms, scale) {
  const poly = outlineOf(room)
  if (poly.length !== 4 || !validOutline(poly) || !(scale > 0)) return null
  const xs = [...new Set(poly.map((p) => p.x))].sort((a, b) => a - b),
    ys = [...new Set(poly.map((p) => p.y))].sort((a, b) => a - b)
  if (xs.length !== 2 || ys.length !== 2) return null
  const all = rooms.flatMap(outlineOf)
  const far = (axis, values) => {
    const edges = poly.flatMap((p, i) => (p[axis] === poly[(i + 1) % 4][axis] ? [i] : []))
    const counts = values.map((value) => {
      const i = edges.find((e) => poly[e][axis] === value)
      const { whole, partial } = wallLinks(rooms, room, [i, (i + 1) % 4], new Set([i]))
      return whole.length * 2 + partial.length
    })
    const valuesAll = all.map((p) => p[axis])
    return counts[0] === counts[1] ? values[0] + values[1] > Math.min(...valuesAll) + Math.max(...valuesAll) : counts[0] > counts[1]
  }
  return {
    poly,
    x: xs[0],
    y: ys[0],
    right: xs[1],
    bottom: ys[1],
    fixRight: far('x', xs),
    fixBottom: far('y', ys),
    width: (xs[1] - xs[0]) / scale,
    depth: (ys[1] - ys[0]) / scale,
  }
}

export function resizeRectangle(frame, width, depth, scale) {
  if (!frame || ![width, depth, scale].every((v) => Number.isFinite(v) && v > 0) || width > 1000 || depth > 1000) return []
  const x = frame.fixRight ? frame.right - width * scale : frame.x
  const y = frame.fixBottom ? frame.bottom - depth * scale : frame.y
  return frame.poly.map((p) => changedPoint(p, { x: p.x === frame.x ? x : x + width * scale, y: p.y === frame.y ? y : y + depth * scale }))
}

export function strandedFurniture(changes, furnitures) {
  const map = new Map(changes.map((c) => [c.id, c]))
  return furnitures.filter((f) => {
    const c = map.get(f.roomId)
    return c && placed(f) && fitsRoom(f, c.before) && !fitsRoom(f, c.after)
  })
}
