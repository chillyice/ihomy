import { anchorKey, normalizedItem, sameId, hasPair } from './itemLocation'
import { ITEM_MARK_SOURCE } from '@/utils/dict'

export function itemDraft(row = {}) {
  const item = normalizedItem(row)
  return {
    ...item,
    name: item.name ?? '',
    type: item.type || 'OTHER',
    visibility: item.visibility || 'FAMILY',
    quantity: item.quantity == null ? null : Number(item.quantity),
    shelfLife: item.shelfLife == null ? null : Number(item.shelfLife),
    storedAt: item.storedAt?.replace?.('T', ' ').slice(0, 19) ?? null,
  }
}

export function destinations(houses, rooms, furniture, labels) {
  const home = new Map(houses.map((h) => [String(h.id), h]))
  const byRoom = new Map(rooms.map((r) => [String(r.id), r]))
  const path = (r, f) => {
    const h = r && home.get(String(r.houseId))
    return {
      roomId: r?.id ?? null,
      furnitureId: f?.id ?? null,
      houseId: h?.id ?? null,
      familyId: h?.familyId ?? r?.familyId ?? f?.familyId,
      key: f ? 'f' + f.id : 'r' + r.id,
      room: r,
      label: [h?.name, r?.floor != null ? r.floor + 'F' : '', r?.name, !r && labels.library, f?.name].filter(Boolean).join(' › '),
    }
  }
  const rows = [{ key: 'none', houseId: null, roomId: null, furnitureId: null, label: labels.none }]
  const choices = rows.concat(
    rooms.map((r) => path(r)),
    furniture.filter((f) => f.roomId == null || byRoom.has(String(f.roomId))).map((f) => path(byRoom.get(String(f.roomId)), f)),
  )
  // 两个同名柜可能就在同一房间，完整路径仍相同。只在有歧义时附上稳定编号。
  const counts = new Map()
  for (const { label } of choices) counts.set(label, (counts.get(label) || 0) + 1)
  for (const d of choices) if (counts.get(d.label) > 1 && d.key !== 'none') d.label += ' · #' + (d.furnitureId ?? d.roomId)
  return choices
}

// 物品的归属家庭随创建确定。无房屋的目标（含未归属的家具库）属于当前家庭。
export function allowsDestination(row, target, familyId) {
  if (!row?.id || !target) return true
  const owner = row.familyId ?? row.family_id
  const to = target.familyId ?? (target.houseId == null ? familyId : null)
  return owner == null || to == null || sameId(owner, to)
}

export function changeTarget(item, target, original) {
  const { houseId, roomId, furnitureId } = target
  const next = { ...item, houseId, roomId, furnitureId }
  if (anchorKey(item) === anchorKey(next)) return next
  const prior = anchorKey(next) === anchorKey(original) ? original : null
  return { ...next, relX: prior?.relX ?? null, relY: prior?.relY ?? null, markSource: prior ? prior.markSource : ITEM_MARK_SOURCE.NONE }
}

export function anchorFields(target) {
  return {
    replaceAnchor: true,
    ...(target.furnitureId != null ? { furnitureId: target.furnitureId } : target.roomId != null ? { roomId: target.roomId } : {}),
  }
}
const keys = [
  'name',
  'aliases',
  'position',
  'imageUrl',
  'type',
  'visibility',
  'unit',
  'quantity',
  'note',
  'storedAt',
  'shelfLife',
  'shelfLifeUnit',
]
export function itemPatch(source, draft) {
  const original = itemDraft(source),
    create = original.id == null
  const body = create ? {} : { expectedLocationVersion: original.locationVersion }
  const clear = []
  for (const k of keys) {
    const next = typeof draft[k] === 'string' ? draft[k].trim() : draft[k]
    if (!create && (draft[k] === original[k] || (next ?? '') === (original[k] ?? ''))) continue
    if (next == null || next === '') {
      if (!create) clear.push(k)
    } else body[k] = next
  }
  if (clear.length) body.clearFields = clear
  const moved = anchorKey(original) !== anchorKey(draft)
  if (create || moved) Object.assign(body, anchorFields(draft))
  if (create || moved || ['markSource', 'relX', 'relY'].some((k) => draft[k] !== original[k])) {
    if (draft.markSource === ITEM_MARK_SOURCE.MANUAL && hasPair(draft)) {
      Object.assign(body, { markSource: ITEM_MARK_SOURCE.MANUAL, relX: draft.relX, relY: draft.relY })
    } else body.markSource = ITEM_MARK_SOURCE.NONE
  }
  return body
}

export function relocation(source, target, position) {
  const i = normalizedItem(source)
  const body = { id: i.id, expectedLocationVersion: i.locationVersion }
  if (anchorKey(i) !== anchorKey(target)) Object.assign(body, anchorFields(target), { markSource: ITEM_MARK_SOURCE.NONE })
  if (position != null && position.trim() !== i.position) {
    if (position.trim()) body.position = position.trim()
    else body.clearPosition = true
  }
  return body
}

export function versionsFor(choices, houses) {
  const ids = new Set(
    choices
      .map((i) => normalizedItem(i).houseId)
      .filter((id) => id != null)
      .map(String),
  )
  const versions = {}
  for (const id of ids) {
    const version = houses.find((h) => sameId(id, h.id))?.planVersion
    if (version != null) versions[id] = version
  }
  return versions
}

export function snapshotVersions(choices, versions) {
  const selected = {}
  for (const choice of choices) {
    const id = normalizedItem(choice).houseId
    if (id != null && versions[id] != null) selected[id] = versions[id]
  }
  return selected
}
