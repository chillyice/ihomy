import { describe, it, expect } from 'vitest'
import { effectScope } from 'vue'
import { useWorkGains } from './useWorkGains'
import { sceneChoices, timeLeft, capFor, quantity, remainingRuns } from './sceneWork'
describe('scene orders', () => {
  it('shows remaining runs or infinity independently of material estimates', () => {
    const t = (_, { n }) => n + '次'
    expect(remainingRuns({ times: 7, done: 2 }, t)).toBe('5次')
    expect(remainingRuns({ times: 0, done: 2 }, t)).toBe('∞')
    expect(remainingRuns({ times: 1, done: 1 }, t)).toBe('0次')
  })
  it('isolates tier and hides combat and recycling', () => {
    const rows = ['A', 'B', 'C', 'RECYCLE_D'].map((code, i) => ({ code, battle: i === 2, definition: { code, skill: 'WOOD' } }))
    const jobs = [{ tier: 2, targets: [{ action: 'B' }] }]
    expect(sceneChoices(rows, jobs, 1)).toEqual([rows[0]])
    expect(sceneChoices(rows, jobs, 2)).toEqual([rows[1]])
    expect(sceneChoices(rows, jobs, 0)).toEqual(rows.slice(0, 2))
  })
  it('groups available jobs first without reordering peers or changing the source', () => {
    const rows = ['LOCKED', 'MATERIALS', 'READY', 'BUILDING', 'READY', 'MATERIALS'].map((state, i) => ({ code: String(i), state }))
    expect(sceneChoices(rows, [], 0).map((r) => r.code)).toEqual(['2', '4', '1', '5', '3', '0'])
    expect(rows.map((r) => r.code)).toEqual(['0', '1', '2', '3', '4', '5'])
  })
  it('stops finite timers at their last cycle and never invents an endless ETA', () => {
    const timer = { start: 100, unit: 5000, cycles: 3 }
    expect(timeLeft(timer, 6300)).toEqual({ cycle: 3800, total: 8800 })
    expect(timeLeft(timer, 17000)).toEqual({ cycle: 0, total: 0 })
    expect(timeLeft({ ...timer, cycles: Infinity }, 6300)).toEqual({ cycle: 3800, total: null })
    expect(timeLeft(null, 0)).toBeNull()
  })
  it('keeps ranges and caps quantities', () => {
    expect(quantity({ qty: 2, qtyMax: 5 })).toBe('2–5')
    expect(capFor({ available: 100000 })).toBe(9999)
    expect(capFor({ available: 0 })).toBe(0)
  })
  it('counts server xp independently of items and only during the current online queue', () => {
    const scope = effectScope()
    const gains = scope.run(() =>
      useWorkGains(
        (x) => x,
        () => '',
      ),
    )
    try {
      gains.showGains({ workSkillXp: { WOOD: 6 } })
      gains.showGains({ workSkillXp: { WOOD: 5, CRAFT: 10 } })
      gains.showGains({ offline: true, workSkillXp: { WOOD: 200 } })
      expect(gains.workSkillXp.value).toEqual({ WOOD: 11, CRAFT: 10 })
      gains.resetTotals()
      expect(gains.workSkillXp.value).toEqual({})
    } finally {
      scope.stop()
    }
  })
})
