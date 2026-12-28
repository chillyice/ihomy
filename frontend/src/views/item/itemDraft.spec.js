import { describe, it, expect } from 'vitest'
import { allowsDestination, itemDraft, itemPatch, changeTarget, destinations, relocation, versionsFor } from './itemDraft'
import {
  updateSelection,
  locateInPlan,
  relativePoint,
  markerFrame,
  orderMatches,
  levelOf,
  filterMatches,
  checkReason,
  canEditItem,
  locationFilters,
} from './itemLocation'
import { previewPlan } from './previewPlan'

const L = [
  { x: 0, y: 0 },
  { x: 300, y: 0 },
  { x: 300, y: 150 },
  { x: 400, y: 150 },
  { x: 400, y: 300 },
  { x: 0, y: 300 },
]
const room = { id: 1, houseId: 7, floor: 0, name: '书房', geometry: JSON.stringify(L) }
const cabinet = { id: 2, roomId: 1, x: 0, y: 0, w: 40, h: 60, name: '玄关柜' }
const placed = {
  id: 13,
  house_id: 7,
  house_name: '家',
  room_id: 1,
  room_name: room.name,
  furniture_id: 2,
  furniture_name: cabinet.name,
  floor: 0,
  mark_source: 'MANUAL',
  rel_x: 0,
  rel_y: 1,
  location_version: 3,
  can_edit: 1,
  furniture_placed: 1,
  can_map: 1,
  name: '钥匙',
  position: '第一格',
  visibility: 'PRIVATE',
  image_url: '/files/photo.jpg',
  quantity: 1,
  aliases: '备用,匙',
  stored_at: '2025-01-03 04:45:00',
  shelf_life: 3,
  shelf_life_unit: 'MONTH',
}
const home = [{ id: 7, name: '家', planVersion: 54 }]
const dest = destinations(home, [room], [cabinet], { none: '—', library: '库' })

describe('item updates', () => {
  it('changes only the specified metadata in list and cabinet forms', () => {
    const draft = itemDraft(placed)
    expect(itemPatch(placed, { ...draft, note: 'changed', quantity: 2 })).toEqual({
      expectedLocationVersion: 3,
      note: 'changed',
      quantity: 2,
    })
    expect(itemPatch(draft, { ...draft, name: '新名' })).toEqual({ expectedLocationVersion: 3, name: '新名' })
  })
  it('clears only explicitly removed values', () => {
    expect(itemPatch(placed, { ...itemDraft(placed), position: '', imageUrl: null, storedAt: null, quantity: 0 })).toEqual({
      expectedLocationVersion: 3,
      quantity: 0,
      clearFields: ['position', 'imageUrl', 'storedAt'],
    })
  })
  it('creates a single effective anchor and never invents a center point', () => {
    const patch = itemPatch({}, { ...itemDraft(placed), id: null, name: 'first', markSource: null, relX: null, relY: null })
    expect(patch).toMatchObject({ name: 'first', furnitureId: 2, markSource: 'NONE', replaceAnchor: true })
    expect(patch).not.toHaveProperty('roomId')
    expect(patch).not.toHaveProperty('relX')
  })
  it('discards the previous marker when moving and restores a cancelled selection', () => {
    const first = itemDraft(placed)
    const moved = changeTarget(first, dest[1], first)
    expect(itemPatch(first, moved)).toEqual({ expectedLocationVersion: 3, roomId: 1, markSource: 'NONE', replaceAnchor: true })
    expect(moved.position).toBe(first.position)
    expect(itemPatch(first, changeTarget(moved, dest[2], first))).toEqual({ expectedLocationVersion: 3 })
  })
  it('never sends empty IDs or stale points in a batch', () => {
    expect(relocation(placed, dest[0])).toEqual({ id: 13, expectedLocationVersion: 3, replaceAnchor: true, markSource: 'NONE' })
    expect(relocation(placed, dest[2], ' ')).toEqual({ id: 13, expectedLocationVersion: 3, clearPosition: true })
    expect(versionsFor([placed], home)).toEqual({ 7: 54 })
  })
  it('checks home ownership in lists and cabinet batches including the unassigned option', () => {
    const item = { id: 1, family_id: 410 }
    expect(allowsDestination(item, { houseId: 7, familyId: 420 }, 410)).toBe(false)
    expect(allowsDestination(item, { houseId: 8, familyId: '410' }, 420)).toBe(true)
    expect(allowsDestination({ id: 1, familyId: 410 }, { key: 'none' }, 420)).toBe(false)
    expect(allowsDestination(item, { key: 'none' }, 410)).toBe(true)
    expect(allowsDestination({}, { houseId: 9, familyId: 410 }, 420)).toBe(true)
  })
  it('separates readonly rows and hidden selection counts from writable locations', () => {
    expect(canEditItem({ ...placed, can_edit: 0 })).toBe(false)
    expect(checkReason({ ...placed, can_edit: false, check_anchor: 1 })).toBe('')
    expect(checkReason({ ...placed, outside: true, check_mark: true })).toBe('adjustBox')
    expect(checkReason({ ...placed, furniture_placed: 0, check_mark: true })).toBe('notPlaced')
  })
})

describe('location accuracy on the main canvas and the home preview', () => {
  const locate = (row, options = cabinet) => locateInPlan(row, { 1: room }, { 2: options })
  it('keeps the legitimate boundary, center and zero', () => {
    expect(locate(placed)).toMatchObject({ level: 'point', x: 0, y: 60 })
    for (const d of [0, 0.5, 1]) {
      expect(locate({ ...placed, rel_x: d, rel_y: d })).toMatchObject({ level: 'point', x: 40 * d, y: 60 * d })
    }
  })
  it('distinguishes a historic center, an unavailable cabinet and an unplaced room', () => {
    expect(locate({ ...placed, mark_source: null, rel_x: 0.5, rel_y: 0.5 }).level).toBe('furniture')
    expect(locate({ ...placed, rel_x: null }).level).toBe('furniture')
    expect(locate(placed, { ...cabinet, x: null }).level).toBe('room')
    expect(locate(placed, { ...cabinet, roomId: null }).level).toBe('text')
    expect(locate({ ...placed, furniture_id: 22 }).level).toBe('text')
    expect(locate({ ...placed, furniture_id: null, room_id: null }).level).toBe('text')
  })
  it('checks both the click and its rounded representation against concave edges', () => {
    const frame = markerFrame(room)
    expect(relativePoint(frame, { x: 375, y: 50 })).toBeNull()
    expect(relativePoint(frame, { x: 300, y: 50 })).toEqual({ relX: 0.75, relY: 0.1667 })
    expect(locate({ ...placed, furniture_id: null, rel_x: 0.9, rel_y: 0.1 }).level).toBe('room')
  })
  it('shows only manual pins on the home card', () => {
    const items = [placed, { ...placed, id: 14, mark_source: null }, { ...placed, id: 15, rel_x: null }]
    const p = previewPlan({ rooms: [room], furnitures: [cabinet], items }, [])
    expect(p.items).toEqual([{ id: 13, name: '钥匙', ax: 0, ay: 60 }])
    expect(relativePoint(markerFrame(room), { x: p.roomPts[0].cx, y: p.roomPts[0].cy })).toBeTruthy()
  })
})

it('orders matches by relevance, including aliases, and deduplicates without relying on markers', () => {
  const rows = [
    { ...placed, id: 11, name: '钥匙圈' },
    { ...placed, id: 12, name: '门禁', aliases: '钥匙' },
    { ...placed, id: 13, house_id: 2 },
    { ...placed, id: 14 },
    { ...placed, id: 14 },
  ]
  expect(orderMatches(rows, '钥匙', 7).map((it) => it.id)).toEqual([14, 13, 12, 11])
  expect(levelOf({ ...placed, can_map: 0 })).toBe('text')
  expect(levelOf({ ...placed, location_level: 'room' })).toBe('room')
  expect(filterMatches([{ ...placed, can_map: 0 }, placed], 'unmarked', 7)).toHaveLength(1)
  expect(locationFilters(rows, '未归属').find((r) => r.key === 'h7').count).toBe(4)
})

it('does not resurrect the snake-case anchor or pin when a form explicitly clears it', () => {
  const original = itemDraft({ id: 9, room_id: 2, furniture_id: 4, rel_x: 0.3, rel_y: 0.8, mark_source: 'MANUAL' })
  const empty = changeTarget(original, { roomId: null, furnitureId: null, houseId: null }, original)
  expect(itemDraft(empty)).toMatchObject({ roomId: null, furnitureId: null, relX: null, relY: null, markSource: 'NONE' })
})

it('多选按 ID 打开或取消，不清空筛选范围外已勾选的内容', () => {
  const kept = [8, 31]
  const current = updateSelection(kept, 9, true)
  expect(current).toEqual([8, 31, 9])
  expect(kept).toEqual([8, 31])
  expect(updateSelection(current, '9', true)).toBe(current)
  expect(updateSelection(current, '31', false)).toEqual([8, 9])
})
