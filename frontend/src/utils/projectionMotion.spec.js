import { expect, it } from 'vitest'
import { projectionCoordinate } from './projectionMotion'
import { CASEMENTS, sashAtAngle } from './windowSash'

it('moves through intermediate solar bearings and reverses from the current bearing', () => {
  const sample = projectionCoordinate(140)
  expect(sample(200, 0, 600)).toBe(140)
  expect(sample(200, 150, 600)).toBe(155)
  expect(sample(160, 300, 600)).toBe(170)
  expect(sample(160, 600, 600)).toBe(165)
  expect(sample(160, 900, 600)).toBe(160)
})

it('keeps each free sash tip on its hinge arc and honours reduced motion mid-turn', () => {
  for (const sash of CASEMENTS) {
    const sample = projectionCoordinate(0, true)
    const target = Math.PI / 3
    sample(target, 0, 600)
    const pose = sashAtAngle(sash, sample(target, 300, 600))
    expect(pose.angle).toBeCloseTo(target / 2)
    expect(Math.hypot(pose.tipX - sash.hinge, pose.depth)).toBeCloseTo(Math.abs(sash.latch - sash.hinge))
    expect(sample(target, 301, 0)).toBe(target)
    expect(sample(target, 350, 600)).toBe(target)
  }
})
