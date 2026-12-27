import { describe, expect, it } from 'vitest'
import { chargeMs, createField, farmJob, fieldTargets, pickForce, takeStep } from './fieldHands'

const ids = (state) => fieldTargets(state).map(({ id }) => id)
function expectFinished(state) {
  expect(state.done).toBe(true)
  expect(fieldTargets(state)).toEqual([])
  const before = JSON.stringify(state)
  expect(takeStep(state, 0, 0.5)).toBe('')
  expect(JSON.stringify(state)).toEqual(before)
}

describe('field gestures', () => {
  it('changes the sample, leaves wrong sprigs on the tray and never accepts a stem twice', () => {
    for (let tier = 1; tier <= 9; tier++) {
      const s = createField('FORAGE', tier, 3)
      const match = (id) => s.kinds[id] === s.order[s.step]
      expect(
        takeStep(
          s,
          ids(s).find((id) => !match(id)),
        ),
      ).toBe('mismatch')
      expect(s.picked).toEqual([])
      for (let i = 0; i < 4; i++) {
        const target = ids(s).find(match)
        expect(takeStep(s, target)).toBe('picked')
        expect(takeStep(s, target)).toBe('')
      }
      expectFinished(s)
    }
  })
  it('only moves along the ore seam after a well-aimed strike on either sweep', () => {
    const s = createField('STONE', 1, 1)
    expect(takeStep(s, 1, 0.62)).toBe('')
    expect(takeStep(s, 0, pickForce(chargeMs * 0.38))).toBe('weak')
    expect(takeStep(s, 0, pickForce(chargeMs * 1.12))).toBe('hard')
    for (let i = 0; i < 4; i++) expect(takeStep(s, i, pickForce(chargeMs * (i + 0.54)))).toBe('cracked')
    expectFinished(s)
  })
  it('routes all livestock around rocks without jumping diagonally or wrapping over the edge', () => {
    for (let tier = 1; tier <= 9; tier++) {
      for (let round = 0; round < 2; round++) {
        const s = createField('RANCH', tier, round)
        expect(ids(s)).toEqual([0, 10])
        expect(takeStep(s, 0)).toBe('guided')
        expect(takeStep(s, 5)).toBe('guided')
        expect(s.trail).toEqual([5])
        for (const id of [1, 4, 6, 9, 11]) expect(takeStep(s, id)).toBe('')
        const path = s.blocks.includes(1) ? [10, 11, 12, 7, 2, 3, 4, 9] : [0, 1, 2, 7, 12, 13, 14, 9]
        for (const id of path) expect(takeStep(s, id)).toBe('guided')
        expectFinished(s)
      }
    }
  })
  it('requires all three plots to be tilled then sown, and three irrigation stages', () => {
    const s = createField('FARM', 1, 0)
    expect(farmJob(s)).toBe('hoe')
    expect(takeStep(s, 3)).toBe('')
    for (const id of [1, 2, 0]) expect(takeStep(s, id)).toBe('turned')
    expect(farmJob(s)).toBe('sow')
    expect(takeStep(s, 3)).toBe('')
    for (const id of [2, 0, 1]) expect(takeStep(s, id)).toBe('seeded')
    expect(farmJob(s)).toBe('water')
    for (let i = 1; i <= 3; i++) {
      expect(ids(s)).toEqual([3])
      expect(takeStep(s, 3)).toBe('sprout')
      expect(s.watered).toBe(i)
    }
    expectFinished(s)
  })
})
