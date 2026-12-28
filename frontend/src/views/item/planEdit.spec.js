import { describe, it, expect } from 'vitest'
import { nearbySnaps, roomTemplate, badSegment, nextVertex, validOutline, placeTemplate } from './roomDraft'
import { buildRoom, polyArea, polysOverlap, insideOrOn } from './floorPlanCanvasUtil'
import {
  translatedEdge,
  editPreview,
  resizeOutline,
  adjustVertex,
  placed,
  fitsRoom,
  projectFurniture,
  nearestWall,
  placeInRoom,
  areaM,
  furnitureRect,
} from './planEdit'
import { roomCaption, furnitureLabel, measurePreview } from './planLabels'
const p = (x, y) => ({ x, y })
const room = (id, x, y, w, h) => ({ id, name: String(id), poly: placeTemplate(roomTemplate(w, h), p(x, y), 1) })
const a = room(1, 0, 0, 360, 320),
  b = room(2, 360, 0, 480, 320)
describe('D01–D06 · draw, correct, measure and edit', () => {
  it('输入尺寸时预览两间房的新标注，共墙只标一次', () => {
    const changes = editPreview([a, b], a, resizeOutline(a.poly, 0, 4.2, 100, 'start'), false).changes
    const scene = measurePreview(changes, { id: 1, index: 0 }, 100, 1)
    expect(scene.fixed).toEqual({ x: 0, y: 0 })
    expect(scene.labels.filter((m) => m.active).map((m) => m.value)).toEqual(['4.20'])
    expect(scene.labels).toHaveLength(7)
    expect(scene.labels.filter((m) => m.value === '4.20')).toHaveLength(4)
    for (const item of scene.rooms.values()) expect(polyArea(item.poly)).toBeCloseTo(134400)
    const tiny = measurePreview(changes, { id: 1, index: 0 }, 100, 0.02)
    expect(tiny.labels.map((m) => m.active)).toEqual([true])
  })
  it.each(['ne', 'nw', 'se', 'sw'])('respects %s cutout, area and label position', (key) => {
    const poly = roomTemplate(4, 3, 1, 1.5, key)
    expect(polyArea(poly)).toBeCloseTo(10.5)
    expect(insideOrOn(p(key.includes('w') ? 0.4 : 3.6, key.includes('n') ? 0.4 : 2.6), poly)).toBe(false)
    const r = buildRoom({ geometry: JSON.stringify(roomTemplate(5, 5, 4, 4, key)) })
    expect(insideOrOn(p(r.cx, r.cy), r.poly)).toBe(true)
  })
  it('分清共用坐标、相邻的墙角、窄走道的两侧和不同缩放率', () => {
    const c = room(3, 386, 0, 320, 320)
    expect(nearbySnaps(p(360, 2), [a, b], 1, true)).toHaveLength(1)
    expect(nearbySnaps(p(360, 2), [a, b], 1, true, true).map((x) => x.id)).toEqual([1, 2])
    expect(nearbySnaps(p(373, 2), [a, c], 1, true).map((x) => x.point)).toEqual([p(360, 0), p(386, 0)])
    expect(nearbySnaps(p(373, 2), [a, c], 1, false)).toHaveLength(0)
    expect(nearbySnaps(p(373, 2), [a, c], 2, true)).toHaveLength(0)
    const walls = nearbySnaps(p(373, 120), [a, c], 1, true)
    expect(walls.map((c) => [c.kind, c.point.x])).toEqual([
      ['edge', 360],
      ['edge', 386],
    ])
  })
  it('keeps the open draft and identifies the crossed edge', () => {
    const points = [p(0, 0), p(4, 3), p(0, 3)]
    expect(badSegment(points, p(4, 0))).toBe(0)
    expect(badSegment(points, p(2, 3))).toBe(1)
    expect(badSegment(points, points[0], true)).toBe(-1)
    expect(nextVertex(p(8, 10), 1.111, 270, 100)).toEqual(p(8, -101.1))
    expect(nextVertex(p(1, 0), 0, 90, 100)).toBeNull()
  })
  it('changes both dimensions once and preserves the fixed endpoint and total area', () => {
    const next = resizeOutline(a.poly, 0, 4.2, 100, 'start')
    const preview = editPreview([a, b], a, next)
    expect(preview.valid).toBe(true)
    expect(preview.overlap).toEqual([])
    expect(preview.review).toEqual([])
    expect(preview.changes.map((c) => areaM(c.after, 100))).toEqual(['13.44', '13.44'])
    expect(a.poly[1].x).toBe(360)
    expect(resizeOutline(a.poly, 0, 4.2, 100, 'end')).toEqual(room(5, -60, 0, 420, 320).poly)
    expect(editPreview([a, b], a, resizeOutline(a.poly, 0, 9, 100)).valid).toBe(false)
  })
  it('moves a sloped wall along its normal only', () => {
    expect(translatedEdge(p(10, 10), p(90, 90), p(50, 10))).toEqual([p(30, -10), p(110, 70)])
    expect(translatedEdge(p(0, 0), p(20, 0), p(100, 30))).toEqual([p(0, 30), p(20, 30)])
  })
  it('does not silently drag T-junctions, a third room or corner-only neighbours', () => {
    const next = resizeOutline(a.poly, 0, 3, 100)
    const half = room(3, 360, 0, 180, 120),
      corner = room(4, 360, 320, 100, 100)
    const result = editPreview([a, half, corner], a, next)
    expect(result.changes).toHaveLength(1)
    expect(result.review).toEqual(['3'])
    expect(editPreview([a, b, room(5, 360, 0, 60, 320)], a, next).review).toEqual(['2', '5'])
    expect(editPreview([a, b], a, next, true).changes).toHaveLength(1)
  })
  it('only reviews walls whose topology would change', () => {
    const insert = (idx) => editPreview([a, b], a, adjustVertex(a.poly, idx, false, 0.25))
    expect(insert(0).review).toEqual([])
    expect(insert(1).detached).toEqual(['2'])
    const remove = (idx) => editPreview([a, b], a, adjustVertex(a.poly, idx, true))
    expect(remove(0).review).toEqual([])
    expect(remove(1).review).toEqual(['2'])
  })
  it('supports inserting and removing corners without dropping below three', () => {
    const poly = adjustVertex(a.poly, 3, false, 0.25)
    expect(poly.at(-1)).toEqual(p(0, 240))
    expect(adjustVertex(poly, 4, true)).toEqual(a.poly)
    expect(adjustVertex(a.poly.slice(0, 3), 0, true)).toEqual([])
    expect(validOutline(adjustVertex(a.poly, 0, false, 0))).toBe(false)
  })
  it('detects coincident interiors even when every vertex lies on an edge', () => {
    expect(polysOverlap(a.poly, b.poly)).toBe(false)
    expect(polysOverlap(a.poly, a.poly.slice().reverse())).toBe(true)
    expect(polysOverlap(a.poly, room(5, 150, 0, 500, 320).poly)).toBe(true)
  })
})
describe('D08 / D10 / D11 · cabinet placement', () => {
  it('includes legal boundary points but rejects a cabinet crossing a notch', () => {
    const u = [p(0, 0), p(100, 0), p(100, 100), p(60, 100), p(60, 50), p(40, 50), p(40, 100), p(0, 100)]
    expect(fitsRoom({ x: 10, y: 15, w: 80, h: 80 }, u)).toBe(false)
    expect(fitsRoom({ x: 0, y: 0, w: 40, h: 100 }, u)).toBe(true)
    expect(placed({ x: 0, y: null, w: 50, h: 30 })).toBe(false)
    expect(nearestWall({ x: 2, y: 4, w: 100, h: 60 }, a.poly).target.x).toBe(0)
  })
  it('projects a snapped cabinet onto the inward hundredth of a pixel without resizing it', () => {
    const r = { id: 90, poly: [p(-65.217, 21.144), p(884.437, 21.144), p(884.437, 782.29888916), p(-65.217, 782.29888916)] }
    const check = (x, y) => projectFurniture({ x, y, w: 40, h: 80 }, [r], null)
    expect(check(844.437, 702.29888916)).toMatchObject({ valid: true, box: { x: 844.43, y: 702.29, w: 40, h: 80 } })
    expect(check(-65.217, 21.144)).toMatchObject({ valid: true, box: { x: -65.21, y: 21.15, w: 40, h: 80 } })
    expect(check(649.37, 702.3).valid).toBe(false)
    const target = nearestWall({ x: 649.37, y: 604.03, w: 40, h: 80 }, r.poly).target
    expect(check(target.x, target.y).box.y).toBe(702.29)
  })
  it('never guesses the first room and preserves the same physical size', () => {
    for (const scale of [100, 150]) {
      const box = furnitureRect(p(180, 120), scale, 0.36 * scale)
      expect(box.w / scale).toBe(1)
      expect(placeInRoom(box, [a, b]).room).toBe(a)
      expect(placeInRoom(box, [a, room(8, 0, 0, 400, 400)]).valid).toBe(false)
      expect(placeInRoom({ ...box, y: -400 }, [a, b]).room).toBeNull()
    }
  })
})

describe('household labels in crowded rooms', () => {
  const r = buildRoom({ name: '书房', geometry: JSON.stringify([p(0, 0), p(360, 0), p(360, 320), p(0, 320)]) })
  it('moves a caption away from occupied space before dropping its area', () => {
    const desk = { x: 170, y: 130, w: 140, h: 60 }
    const label = roomCaption(r, 0.5, [desk], true)
    expect(label.text).toBe('书房')
    expect(label.area).toBe(true)
    expect(Math.abs(label.y - 160)).toBeGreaterThan(60)
    expect(roomCaption(r, 0.03, [], true)).toBeNull()
  })
  it('keeps long cabinet names readable at low zoom', () => {
    const cabinet = { name: '靠近客厅的一组收纳柜', w: 100, h: 55 }
    expect(furnitureLabel(cabinet, 0.5)).toBe('靠近客…')
    expect(furnitureLabel(cabinet, 0.1)).toBeNull()
  })
})
