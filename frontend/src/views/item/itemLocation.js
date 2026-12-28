import { insideOrOn, labelPoint, parseGeom } from './floorPlanCanvasUtil'
import { placed, fitsRoom, centerOf } from './planEdit'
import { ITEM_MARK_SOURCE } from '@/utils/dict'

import { sameId, canSeePlan, placePath, hasFloor } from '@/utils/itemLookup'
export { sameId, hasFloor, canSeePlan, placePath, orderMatches } from '@/utils/itemLookup'
// 独立的 Element Plus 复选框只接收布尔值，隐藏筛选项不改变已选集合。
export function updateSelection(ids, id, checked) {
  const selected = ids.some((key) => sameId(key, id))
  if (checked === selected) return ids
  return checked ? [...ids, id] : ids.filter((key) => !sameId(key, id))
}
export function normalizedItem(row = {}) {
  const n = (key) => (Object.hasOwn(row, key) ? row[key] : row[key.replace(/[A-Z]/g, (c) => '_' + c.toLowerCase())]) ?? null
  return {
    ...row,
    houseId: n('houseId'),
    roomId: n('roomId'),
    furnitureId: n('furnitureId'),
    position: row.position ?? '',
    imageUrl: n('imageUrl'),
    relX: n('relX'),
    relY: n('relY'),
    markSource: n('markSource'),
    locationVersion: n('locationVersion'),
    storedAt: n('storedAt'),
    shelfLife: n('shelfLife'),
    shelfLifeUnit: n('shelfLifeUnit'),
  }
}
function ratio(v) {
  return v != null && v !== '' && Number.isFinite(Number(v)) && v >= 0 && v <= 1
}
export function hasPair(item) {
  return ratio(item.relX) && ratio(item.relY)
}
export function isManual(row) {
  const it = normalizedItem(row)
  return it.markSource === ITEM_MARK_SOURCE.MANUAL && hasPair(it)
}
export function anchorKey(i) {
  return i.furnitureId != null ? 'f' + i.furnitureId : i.roomId != null ? 'r' + i.roomId : 'none'
}
export const canEditItem = (row) => row?.can_edit !== false && Number(row?.can_edit) !== 0
export function levelOf(row) {
  if (!canSeePlan(row)) return 'text'
  if (row.location_level && ['point', 'furniture', 'room', 'text'].includes(row.location_level)) return row.location_level
  if (isManual(row) && (row.furniture_id == null || Number(row.furniture_placed) !== 0)) return 'point'
  if (row.furniture_id != null && Number(row.furniture_placed) !== 0) return 'furniture'
  return 'room'
}
export function checkReason(row) {
  if (!canEditItem(row)) return ''
  const i = normalizedItem(row)
  if (row.outside === true || Number(row.outside) === 1) return 'adjustBox'
  if (Number(row.check_anchor) === 1) return 'verifyMark'
  if (i.furnitureId && (!i.roomId || Number(row.furniture_placed) === 0)) return 'notPlaced'
  if (Number(row.check_mark) === 1) return 'verifyMark'
  if (!i.roomId && !i.furnitureId) return 'unassigned'
  if ((i.relX != null || i.relY != null) && !isManual(i)) return 'verifyMark'
  return ''
}

export function markerFrame(room, furn) {
  if (!room) return null
  const poly = room.poly ?? parseGeom(room.geometry)
  if (poly.length < 3) return null
  if (furn) {
    if (!placed(furn) || !fitsRoom(furn, poly)) return null
    const { x, y, w, h } = furn
    return {
      x,
      y,
      w,
      h,
      center: centerOf(furn),
      poly: [
        { x, y },
        { x: x + w, y },
        { x: x + w, y: y + h },
        { x, y: y + h },
      ],
    }
  }
  const x = Math.min(...poly.map((p) => p.x)),
    y = Math.min(...poly.map((p) => p.y))
  const w = Math.max(...poly.map((p) => p.x)) - x,
    h = Math.max(...poly.map((p) => p.y)) - y
  const { cx, cy } = labelPoint(poly, x, y, x + w, y + h)
  return w > 0 && h > 0 ? { x, y, w, h, poly, center: { x: cx, y: cy } } : null
}
export function pinOn(frame, it) {
  if (!frame || !hasPair(it)) return null
  const point = { x: frame.x + frame.w * it.relX, y: frame.y + frame.h * it.relY }
  return insideOrOn(point, frame.poly) ? point : null
}
export function relativePoint(frame, p) {
  if (!frame || !p || !insideOrOn(p, frame.poly)) return null
  const candidate = { relX: Number(((p.x - frame.x) / frame.w).toFixed(4)), relY: Number(((p.y - frame.y) / frame.h).toFixed(4)) }
  return pinOn(frame, candidate) ? candidate : null
}
export function locateInPlan(row, roomIndex, furnitureIndex) {
  const i = normalizedItem(row)
  const f = i.furnitureId != null ? furnitureIndex[i.furnitureId] : null
  const room = roomIndex[i.furnitureId != null ? f?.roomId : i.roomId]
  const frame = room && (!i.furnitureId || f) ? markerFrame(room, f) : null
  const point = i.markSource === ITEM_MARK_SOURCE.MANUAL ? pinOn(frame, i) : null
  if (point) return { level: 'point', room, furniture: f, ...point }
  if (frame && f) return { level: 'furniture', room, furniture: f, ...frame.center }
  const region = f ? markerFrame(room) : frame
  if (region) return { level: 'room', room, ...region.center }
  return { level: 'text' }
}
export function groupLocations(rows, fallback) {
  const groups = new Map()
  for (const row of rows) {
    const key = JSON.stringify([row.house_id, row.floor, row.room_id ?? row.room_name])
    if (!groups.has(key)) groups.set(key, { key, label: placePath({ ...row, furniture_name: null }) || fallback, count: 0, items: [] })
    const group = groups.get(key)
    group.items.push(row)
    group.count++
  }
  return [...groups.values()]
}

export function filterMatches(rows, filter, houseId) {
  if (filter === 'house') return rows.filter((it) => sameId(it.house_id, houseId))
  if (filter === 'unmarked') return rows.filter((it) => levelOf(it) !== 'point')
  return rows
}
export function locationFilters(rows, fallback) {
  const grouped = groupLocations(rows, fallback)
  const list = []
  const levels = new Map()
  for (const r of rows) {
    if (!hasFloor(r)) continue
    const h = 'h' + r.house_id,
      level = h + ':' + r.floor
    for (const [key, label] of [
      [h, r.house_name],
      [level, [r.house_name, r.floor + 'F'].filter(Boolean).join(' › ')],
    ]) {
      if (!levels.has(key)) levels.set(key, { key, label, items: [], count: 0 })
      const part = levels.get(key)
      part.items.push(r)
      part.count++
    }
  }
  for (const v of levels.values()) {
    if (v.key.includes(':') && grouped.some((g) => g.count === v.count && g.items[0] === v.items[0])) continue
    if (v.count < rows.length) list.push(v)
  }
  return list.concat(grouped.filter((g) => g.count !== rows.length))
}
export function levelCaption(row) {
  return { point: 'resultPoint', furniture: 'resultFurniture', room: 'resultRoom', text: 'resultText' }[levelOf(row)]
}
export function levelAction(row) {
  return { point: 'seePoint', furniture: 'seeFurniture', room: 'seeRoom', text: 'readNote' }[levelOf(row)]
}
