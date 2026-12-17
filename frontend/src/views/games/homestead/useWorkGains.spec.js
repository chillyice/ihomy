import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { useWorkGains } from './useWorkGains'

describe('work bar receipts', () => {
  let scope, showGains, workGain, clearGains
  beforeEach(() => {
    vi.useFakeTimers()
    scope = effectScope()
    const gains = scope.run(() => useWorkGains((code) => ({ WOOD: '原木', GEM: '玉石' })[code]))
    workGain = gains.workGain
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
    const first = workGain.value
    expect(first).toMatchObject({ name: '原木', qty: 9 })
    showGains({ extraYield: { WOOD: 1 }, serviceDone: { summary: { gained: { WOOD: 20 } } } })
    expect(workGain.value).toBe(first)
    vi.advanceTimersByTime(first.duration)
    expect(workGain.value).toBeNull()
    showGains({ workGains: { WOOD: 9 } })
    expect(workGain.value.id).not.toBe(first.id)
  })
  it('shows different items in turn without dropping or overwriting the last completed batch', () => {
    showGains({ workGains: { WOOD: 6, GEM: 1, SKIP: 0 } })
    const { duration } = workGain.value
    showGains({ workGains: { GEM: 2, UNKNOWN: 1 }, player: { actionCode: null } })
    expect(workGain.value.qty).toBe(6)
    vi.advanceTimersByTime(duration)
    expect(workGain.value).toMatchObject({ name: '玉石', qty: 3 })
    vi.advanceTimersByTime(duration)
    expect(workGain.value).toMatchObject({ name: 'UNKNOWN', qty: 1 })
    vi.advanceTimersByTime(duration)
    expect(workGain.value).toBeNull()
  })
  it('does not present sales, offline reports, old receipts or inventory changes as work', () => {
    showGains({ coins: 100, items: [{ code: 'WOOD', qty: 99 }], serviceJob: { runs: [{ coins: 4 }] } })
    expect(workGain.value).toBeNull()
    showGains({ offline: { completions: 100 }, workGains: { WOOD: 600 } })
    expect(workGain.value).toBeNull()
    vi.stubGlobal('document', { hidden: true })
    showGains({ workGains: { WOOD: 1 } })
    expect(workGain.value).toBeNull()
    expect(vi.getTimerCount()).toBe(0)
  })
  it('clears live and queued receipts on mode change or disposal', () => {
    showGains({ workGains: { WOOD: 8, GEM: 1 } })
    clearGains()
    expect(workGain.value).toBeNull()
    expect(vi.getTimerCount()).toBe(0)
    showGains({ workGains: { WOOD: 8 } })
    scope.stop()
    expect(vi.getTimerCount()).toBe(0)
  })
})
