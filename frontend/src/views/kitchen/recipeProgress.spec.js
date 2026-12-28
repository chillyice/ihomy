import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope } from 'vue'
import { cookingRevision, createCookingHistory, clearedCooking, mergeCooking } from './recipeProgress'
import { useCookingTimer } from './useCookingTimer'

const at = 1800000000000
const state = { step: 2, checked: [0, 3], owner: 1, end: at + 30100, left: 0, lead: 15 }
const entry = { key: '7.73001', at, rev: '1013807329', state }
const pref = 'kitchen.follow.v1'
describe('跟做进度', () => {
  let prefs, store, api
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(at)
    const disk = new Map()
    vi.stubGlobal('localStorage', { getItem: (k) => disk.get(k), setItem: (k, v) => disk.set(k, v) })
    prefs = {}
    api = {
      all: vi.fn(async () => prefs),
      save: vi.fn(async (k, v) => {
        prefs[k] = v
      }),
    }
    store = (options = {}) => createCookingHistory({ ...entry, api, current: () => true, uid: 8, ...options })
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })
  it('三端版本摘要一致，过滤过期、越界和错版进度', () => {
    expect(cookingRevision({ ingredients: '[]', equipment: '[]', steps: '[]' })).toBe(entry.rev)
    expect(mergeCooking([{ ...entry, at: at - 604800001 }, null, { ...entry, state: { ...state, left: -1 } }])).toEqual([])
    store().save(state)
    expect(store().read(3, 4)).toEqual(state)
    for (const options of [{ uid: 9 }, { key: '1.73001' }, { rev: '123' }]) expect(store(options).read(3, 4)).toBeNull()
    expect(store().read(2, 4)).toBeNull()
    expect(store().read(3, 3)).toBeNull()
  })
  it('离线落盘，重试合并其他菜，完成后旧设备不能回写旧进度', async () => {
    api.all.mockRejectedValueOnce(new Error())
    store().save(state)
    await vi.advanceTimersByTimeAsync(250)
    expect(store().read(3, 4)).toEqual(state)
    prefs[pref] = JSON.stringify([{ ...entry, key: '7.9' }])
    await store().sync()
    expect(JSON.parse(prefs[pref])).toHaveLength(2)
    const tablet = store({ uid: 10 })
    await tablet.sync()
    expect(tablet.read(3, 4)).toEqual(state)
    tablet.save(clearedCooking)
    await vi.advanceTimersByTimeAsync(250)
    await store().sync()
    expect(store().read(3, 4)).toBeNull()
  })
  it('访客和已切换账号不上传', async () => {
    store({ uid: null }).save(state)
    store({ current: () => false }).save(state)
    await vi.advanceTimersByTimeAsync(500)
    expect(api.all).not.toHaveBeenCalled()
  })
  it('按截止时间恢复，暂停和销毁不丢进度，已到点不重新计时', () => {
    const scope = effectScope()
    const changed = vi.fn()
    const timer = scope.run(() => useCookingTimer(null, state, changed))
    vi.advanceTimersByTime(5100)
    expect(timer.left.value).toBe(26)
    expect(changed).not.toHaveBeenCalled()
    timer.toggle(2, 60)
    const paused = timer.snapshot()
    scope.stop()
    expect(changed).toHaveBeenCalledTimes(1)
    vi.advanceTimersByTime(60000)
    const next = effectScope()
    expect(next.run(() => useCookingTimer(null, paused)).left.value).toBe(25)
    expect(next.run(() => useCookingTimer(null, state)).finished.value).toBe(true)
    next.stop()
  })
})
