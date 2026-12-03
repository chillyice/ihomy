import { describe, expect, it } from 'vitest'
import { deskLanes, placeDeskPet } from './deskSpace'
import { petBodyRadius, petFits, petSpan, petWalkDuration, petWalkTarget } from './deskPet'

const lanes = deskLanes(1920, 900, 220, { left: 520, right: 1620 })
const seq = (values) => {
  let i = 0
  return () => values[i++ % values.length]
}

describe('desk pet', () => {
  it('sits fully inside one margin and keeps clear of what is already there', () => {
    const blocker = { left: 1620, right: 1920, top: 0, bottom: 420 }
    const seat = placeDeskPet(lanes, [blocker], 110, () => 0.9)
    expect(seat).toBeTruthy()
    const lane = lanes.find((entry) => seat.x >= entry.left && seat.x <= entry.right)
    expect(lane).toBeTruthy()
    const radius = petBodyRadius(seat.size)
    expect(seat.x - radius).toBeGreaterThanOrEqual(lane.left)
    expect(seat.x + radius).toBeLessThanOrEqual(lane.right)
    expect(seat.y - radius).toBeGreaterThanOrEqual(lane.top)
    expect(seat.y + radius).toBeLessThanOrEqual(lane.bottom)
    expect(petFits(seat, lanes, [blocker])).toBe(true)
  })

  it('gives up when both margins are full', () => {
    const full = [
      { left: 0, right: 960, top: 0, bottom: 900 },
      { left: 960, right: 1920, top: 0, bottom: 900 },
    ]
    expect(placeDeskPet(lanes, full, 110)).toBeNull()
  })

  it('walks only as far as the nearest obstacle at the same height allows', () => {
    const lane = lanes[1]
    const seat = { x: 1770, y: 500, size: 110 }
    const below = { left: 1620, right: 1920, top: 640, bottom: 900 }
    const elsewhere = { left: 220, right: 520, top: 300, bottom: 400 }
    const span = petSpan(seat.y, seat.x, petBodyRadius(seat.size), lane, [below, elsewhere])
    expect(span.top).toBeCloseTo(54.6)
    expect(span.bottom).toBeCloseTo(587.4)
    const target = petWalkTarget(seat.y, span, () => 0.5)
    expect(target).toBeLessThan(seat.y)
    expect(target).toBeGreaterThanOrEqual(span.top)
    expect(target).toBeLessThanOrEqual(span.bottom)
  })

  it('stays put when the free stretch is shorter than the shortest step', () => {
    expect(petWalkTarget(500, { top: 480, bottom: 520 })).toBeNull()
  })

  it('never walks further than the walking cap and keeps the duration readable', () => {
    const span = { top: 0, bottom: 900 }
    const target = petWalkTarget(500, span, () => 0.999)
    expect(Math.abs(target - 500)).toBeLessThanOrEqual(190)
    expect(petWalkDuration(46)).toBe(1000)
    expect(petWalkDuration(4)).toBe(900)
    expect(petWalkDuration(900)).toBe(6000)
  })

  it('rejects a seat that leaves the margin or lands under a panel', () => {
    expect(petFits({ x: 1000, y: 450, size: 110 }, lanes, [])).toBe(false)
    const covering = { left: 1700, right: 1800, top: 400, bottom: 520 }
    expect(petFits({ x: 1770, y: 470, size: 110 }, lanes, [covering])).toBe(false)
    expect(petFits({ x: 1770, y: 700, size: 110 }, lanes, [covering])).toBe(true)
  })

  it('moves the appearance delay into a different slot on every visit', () => {
    const seat = placeDeskPet(lanes, [], 110, seq([0.1, 0.2, 0.3]))
    const other = placeDeskPet(lanes, [], 110, seq([0.9, 0.8, 0.7]))
    expect(seat).not.toEqual(other)
  })
})
