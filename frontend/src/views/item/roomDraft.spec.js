import { describe, it, expect } from 'vitest'
import { roomTemplate, placeTemplate, draftPoint, validOutline } from './roomDraft'
const p = (x, y) => ({ x, y })
const tri = [p(0, 0), p(200, 0), p(200, 100)]
describe('room outline', () => {
  it('allows triangles and concave rooms in either winding', () => {
    expect(validOutline(tri)).toBe(true)
    const l = [...tri, p(100, 100), p(100, 200), p(0, 200)]
    expect(validOutline(l)).toBe(true)
    expect(validOutline(l.reverse())).toBe(true)
  })
  it('rejects crossings, zero edges, retracing and degenerate rooms', () => {
    for (const bad of [
      tri.slice(0, 2),
      [...tri, tri[0]],
      [p(0, 0), p(5, 0), p(10, 0)],
      [...tri, p(200, 50), p(0, 100)],
      [p(0, 0), p(100, 100), p(0, 80), p(150, 0)],
    ])
      expect(validOutline(bad)).toBe(false)
  })
  it('snaps to walls and axes using screen pixels, with an opt-out', () => {
    const rooms = [{ poly: tri }]
    expect(draftPoint(p(60, 7), [], rooms, 1, true)).toEqual(p(60, 0))
    expect(draftPoint(p(60, 7), [], rooms, 2, true)).toEqual(p(60, 7))
    expect(draftPoint(p(195, 160), tri, [], 1, true)).toEqual(p(200, 160))
    expect(draftPoint(p(195, 160), tri, [], 1, false)).toEqual(p(195, 160))
    expect(draftPoint(p(2, 1), tri, [], 1, false)).toBe(tri[0])
  })
})

it('scales template dimensions relative to the chosen corner and rejects invalid cutouts', () => {
  expect(placeTemplate(roomTemplate(4, 3), p(-20, 40), 50)).toEqual([p(-20, 40), p(180, 40), p(180, 190), p(-20, 190)])
  const l = roomTemplate(4, 3, 1, 1.5)
  expect(validOutline(l)).toBe(true)
  expect(l[2]).toEqual(p(3, 1.5))
  for (const w of [4, 5, undefined, NaN]) expect(roomTemplate(4, 3, w, 1)).toEqual([])
})
