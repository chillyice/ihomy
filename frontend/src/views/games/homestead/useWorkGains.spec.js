import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { createWorkSync, useWorkGains } from './useWorkGains'

describe('work bar receipts', () => {
  let scope, showGains, workGains, clearGains, workTotals, resetTotals
  beforeEach(() => {
    vi.useFakeTimers()
    scope = effectScope()
    const gains = scope.run(() =>
      useWorkGains(
        (code) => ({ WOOD: '原木', GEM: '玉石' })[code],
        () => '铜板',
      ),
    )
    workGains = gains.workGains
    showGains = gains.showGains
    clearGains = gains.clearGains
    workTotals = gains.workTotals
    resetTotals = gains.resetTotals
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

  it('首件成交时追加工作，等待轮询并保留首件收入，不重复提交也不丢掉收获', async () => {
    let finish
    const read = vi.fn(
      () =>
        new Promise((resolve) => {
          finish = resolve
        }),
    )
    const submit = vi.fn(async () => ({ workCoins: 5, workGains: { WOOD: 4 } }))
    const sync = createWorkSync(read, showGains)
    const pending = sync.refresh()
    expect(sync.refresh()).toBe(pending)
    const queued = sync.write(submit)
    expect(submit).not.toHaveBeenCalled()
    finish({ workCoins: 4 })
    await queued
    expect(submit).toHaveBeenCalledOnce()
    expect(read).toHaveBeenCalledOnce()
    expect(workTotals.value).toMatchObject([
      { name: '铜板', qty: 9 },
      { name: '原木', qty: 4 },
    ])
  })
  it('刷新失败后可以正常开工，后续对账仍然有效', async () => {
    const read = vi.fn().mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({ workCoins: 2 })
    const sync = createWorkSync(read, showGains)
    sync.refresh()
    await sync.write(async () => ({ workCoins: 3 }))
    await sync.refresh()
    expect(workTotals.value).toMatchObject([{ name: '铜板', qty: 5 }])
  })
  it('议价只累计新增铜板，混合队列的收支、直售、已读回执和离线结算不重算', () => {
    showGains({ workCoins: 4, workGains: { GEM: 1 }, serviceJob: { runs: [{ coins: 4 }] } })
    expect(workGains.value[0]).toMatchObject({ name: '铜板', qty: 4, money: true })
    showGains({ saleCoins: 400, saleExtra: 19, workCoins: 3, serviceDone: { summary: { coins: 7 } } })
    showGains({ saleCoins: 18, serviceDone: { summary: { coins: 7 } } })
    showGains({ offline: { completions: 1 }, workCoins: 30 })
    expect(workTotals.value).toMatchObject([
      { name: '铜板', qty: 7 },
      { name: '玉石', qty: 1 },
    ])
    resetTotals()
    expect(workTotals.value).toEqual([])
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

  it('短提示消失后仍能看本轮在线收获，多收已包含在实际数量内，下一轮清零', () => {
    showGains({ workGains: { WOOD: 8, GEM: 1 }, extraYield: { WOOD: 1 } })
    vi.advanceTimersByTime(1800)
    expect(workGains.value).toEqual([])
    showGains({ workGains: { WOOD: 7 }, extraYield: { WOOD: 2 } })
    showGains({ offline: { completions: 10 }, workGains: { WOOD: 99 } })
    expect(workTotals.value).toMatchObject([
      { code: 'WOOD', qty: 15, extraYield: 3 },
      { code: 'GEM', qty: 1, extraYield: 0 },
    ])
    resetTotals()
    expect(workTotals.value).toEqual([])
    expect(workGains.value).toEqual([])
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
