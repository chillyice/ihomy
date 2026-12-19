import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { useWorkGains } from './useWorkGains'

describe('work bar receipts', () => {
  let scope, showGains, workGains, clearGains
  beforeEach(() => {
    vi.useFakeTimers()
    scope = effectScope()
    const gains = scope.run(() => useWorkGains((code) => ({ WOOD: '原木', GEM: '玉石' })[code]))
    workGains = gains.workGains
    showGains = gains.showGains
    clearGains = gains.clearGains
  })
  afterEach(() => {
    scope.stop()
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })

  it('uses the entire fresh yield exactly once and never derives it from cumulative totals or extra yield', () => {
    showGains({ workGains: { WOOD: 9 }, extraYield: { WOOD: 1 } })
    const first = workGains.value[0]
    expect(first).toMatchObject({ name: '原木', qty: 9, extraYield: 1 })
    showGains({ extraYield: { WOOD: 1 }, serviceDone: { summary: { gained: { WOOD: 20 } } } })
    expect(workGains.value[0]).toBe(first)
    vi.advanceTimersByTime(first.duration)
    expect(workGains.value).toEqual([])
    showGains({ workGains: { WOOD: 9 } })
    expect(workGains.value[0].id).not.toBe(first.id)
  })

  it('shows every gained item at once, merges same codes, and lets each item expire on its own timer', () => {
    showGains({ workGains: { WOOD: 6, GEM: 1, SKIP: 0 } })
    expect(workGains.value.map((row) => [row.name, row.qty])).toEqual([
      ['原木', 6],
      ['玉石', 1],
    ])
    const wood = workGains.value[0]
    const gem = workGains.value[1]
    const duration = wood.duration
    vi.advanceTimersByTime(500)
    showGains({ workGains: { GEM: 2, UNKNOWN: 1 } })
    expect(workGains.value.map((row) => [row.name, row.qty])).toEqual([
      ['原木', 6],
      ['玉石', 3],
      ['UNKNOWN', 1],
    ])
    expect(workGains.value[1].id).toBe(gem.id)
    vi.advanceTimersByTime(duration - 500)
    expect(workGains.value.map((row) => row.name)).toEqual(['玉石', 'UNKNOWN'])
    vi.advanceTimersByTime(500)
    expect(workGains.value).toEqual([])
  })

  it('does not present sales, offline reports, old receipts or inventory changes as work', () => {
    showGains({ coins: 100, items: [{ code: 'WOOD', qty: 99 }], serviceJob: { runs: [{ coins: 4 }] } })
    expect(workGains.value).toEqual([])
    showGains({ offline: { completions: 100 }, workGains: { WOOD: 600 } })
    expect(workGains.value).toEqual([])
    vi.stubGlobal('document', { hidden: true })
    showGains({ workGains: { WOOD: 1 } })
    expect(workGains.value).toEqual([])
    expect(vi.getTimerCount()).toBe(0)
  })

  it('clears live receipts on mode change or disposal', () => {
    showGains({ workGains: { WOOD: 8, GEM: 1 } })
    clearGains()
    expect(workGains.value).toEqual([])
    expect(vi.getTimerCount()).toBe(0)
    showGains({ workGains: { WOOD: 8 } })
    scope.stop()
    expect(vi.getTimerCount()).toBe(0)
  })
})
