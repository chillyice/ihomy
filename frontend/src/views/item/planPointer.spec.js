import { describe, expect, it } from 'vitest'
import { translationPreview } from './planTranslation'
import { buildRoom } from './floorPlanCanvasUtil'
import {
  cornerDrag,
  cornerStart,
  followCorners,
  linkedCorners,
  copyOutline,
  furnitureHandleAt,
  roomHandleAt,
  moveContents,
  placedCopies,
} from './planPointer'

const point = (x, y) => ({ x, y })
const room = buildRoom({ id: 1, geometry: JSON.stringify([point(0, 0), point(100, 0), point(100, 60), point(0, 60)]) })
const desk = Object.freeze({ id: 8, roomId: 1, x: 10, y: 15, w: 40, h: 20 })

it('resumes a separate editable copy without changing the saved form shape', () => {
  const original = [point(0, 0), point(100, 0), point(100, 80)]
  const draft = copyOutline(original)
  expect(draft).toEqual(original)
  draft.pop()
  draft[0].x = 16
  expect(original).toEqual([point(0, 0), point(100, 0), point(100, 80)])
  for (const bad of [null, [], [null], [point(15, NaN)]]) expect(copyOutline(bad)).toBeNull()
})

describe('touch handles', () => {
  it('finds the nearest wall corner or midpoint on either side of the outline at the current zoom', () => {
    expect(roomHandleAt([room], point(-9, 0), 1)).toMatchObject({ kind: 'vertex', i: 0 })
    expect(roomHandleAt([room], point(-9, 0), 2)).toBeNull()
    expect(roomHandleAt([room], point(55, 3), 2)).toMatchObject({ kind: 'edge', i: 0 })
    expect(roomHandleAt([room], point(23, -1), 0.4)).toMatchObject({ kind: 'vertex', i: 0 })
    expect(roomHandleAt([room], point(26, -1), 0.4)).toMatchObject({ kind: 'edge', i: 0 })
  })
  it('prefers the selected room at a shared corner on touch screens', () => {
    const other = buildRoom({ id: 2, geometry: JSON.stringify([point(100, 0), point(180, 0), point(180, 60), point(100, 60)]) })
    expect(roomHandleAt([room, other], point(99, 1), 2, 2).room.id).toBe(2)
    expect(roomHandleAt([other, room], point(99, 1), 2, 1).room.id).toBe(1)
  })
  it('keeps the centre of small furniture available for moving, with edge and corner resize targets', () => {
    expect(furnitureHandleAt(desk, point(30, 25), 0.25)).toBe('')
    expect(furnitureHandleAt(desk, point(30, 16), 1)).toBe('n')
    expect(furnitureHandleAt(desk, point(47, 32), 1)).toBe('se')
    expect(furnitureHandleAt(desk, point(47, 32), 5)).toBe('')
  })
})

it('uses the original neighbours throughout a drag, including Ctrl pressed after movement', () => {
  const poly = copyOutline(room.poly)
  const d = { room: { poly }, origin: cornerStart(poly, 1), idx: 1 }
  const raw = point(120, 12)
  cornerDrag(d, raw, false, [], 0)
  expect(poly).toEqual([point(0, 12), raw, point(120, 60), point(0, 60)])
  cornerDrag(d, raw, true, [point(119, 11)], 6)
  expect(poly).toEqual([point(0, 0), raw, point(100, 60), point(0, 60)])
  cornerDrag(d, raw, false, [point(119, 11)], 6)
  expect(poly).toEqual([point(0, 11), point(119, 11), point(119, 60), point(0, 60)])
  cornerDrag(d, raw, false, [point(119, 11)], 0)
  expect(poly[1]).toEqual(raw)
  expect(d.snapped).toBe(false)
})
it('previews cumulative room movement against the original furniture without modifying parent data', () => {
  const other = { ...desk, id: 9, roomId: 2 }
  const saved = [desk, other, { id: 10, roomId: 1, x: null, y: null }]
  const copies = placedCopies(saved)
  const before = {}
  moveContents(copies, 1, before, 10, 5)
  moveContents(copies, 1, before, -2, 7)
  expect(copies).toEqual([{ ...desk, x: 8, y: 22 }, other])
  expect(before).toEqual({ 8: { x: 10, y: 15, w: 40, h: 20 } })
  expect(placedCopies(saved)).toEqual([desk, other])
})

it('moves both ends of a shared wall once and detaches without leaving stale changes', () => {
  const left = { id: 1, poly: copyOutline(room.poly) }
  const right = { id: 2, poly: room.poly.map((p) => point(p.x + 100, p.y)) }
  const before = copyOutline(right.poly)
  const drag = { room: left, links: linkedCorners([left, right], left, [1, 0, 2]) }
  left.poly[1] = point(120, 5)
  left.poly[2] = point(120, 60)
  expect([...followCorners(drag, false)]).toEqual([right])
  expect(drag.linkedRooms).toEqual([right])
  expect(right.poly).toEqual([point(120, 5), point(200, 0), point(200, 60), point(120, 60)])
  followCorners(drag, true)
  expect(right.poly).toEqual(before)
  expect(drag.linkedRooms).toEqual([])
})

it('previews translation only on the active room and contents, then removes all temporary transforms', () => {
  const neighbor = buildRoom({ id: 2, geometry: JSON.stringify(room.poly.map((p) => point(p.x + 150, p.y))) })
  const layers = ['1', '2', '1', '1'].map((id) => ({
    dataset: { roomLayer: id },
    style: {},
  }))
  let overlap = false
  layers[0].querySelector = () => ({
    classList: {
      toggle(_, v) {
        overlap = v
      },
      remove() {
        overlap = false
      },
    },
  })
  const root = { querySelectorAll: () => layers, querySelector: () => null }
  const start = copyOutline(room.poly)
  const drag = translationPreview(root, [room, neighbor], room)
  drag.update(49, 1, 6)
  expect(drag.shift()).toEqual(point(50, 0))
  expect(overlap).toBe(false)
  for (const i of [0, 2, 3]) expect(layers[i].style).toEqual({ transform: 'translate(50px,0px)' })
  expect(layers[1].style.transform).toBeUndefined()
  drag.update(53, 0, 0)
  expect(overlap).toBe(true)
  expect(drag.outline()[0]).toEqual(point(53, 0))
  expect(room.poly).toEqual(start)
  drag.release()
  expect(overlap).toBe(false)
  expect(layers.every((l) => !l.style.transform && !l.style.willChange)).toBe(true)
})
