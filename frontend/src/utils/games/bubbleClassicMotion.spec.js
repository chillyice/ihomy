import { expect, it } from 'vitest'
import { isShifted, neighbors, fallDistance, pushOffset } from './bubbleClassicMotion'

it('keeps the original contacts after each push, including at the walls', () => {
  for (const shifted of [false, true]) {
    for (const row of [0, 1, 2]) {
      for (const col of [0, 6, 13]) {
        expect(isShifted(row + 1, !shifted)).toBe(isShifted(row, shifted))
        const before = neighbors(row, col, shifted, 14)
        const after = neighbors(row + 1, col, !shifted, 14).filter(([r]) => r > 0)
        expect(after).toEqual(before.map(([r, c]) => [r + 1, c]))
        for (const [r, c] of before) expect(neighbors(r, c, shifted, 14)).toContainEqual([row, col])
      }
    }
  }
})

it('accelerates after release and clears the canvas within 550 ms', () => {
  expect(fallDistance(-10)).toBe(0)
  expect(fallDistance(200)).toBeGreaterThan(2 * fallDistance(100))
  expect(fallDistance(550)).toBeGreaterThan(614)
})

it('slides one row without overshoot', () => {
  expect([-1, 0, 100, 200, 500].map((t) => pushOffset(t, 24))).toEqual([-24, -24, -12, 0, 0])
})
