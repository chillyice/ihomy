import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { orderedDishes, dishList, trackDish } from './dishTasks'
import { cookCommand } from './recipeCommands'
vi.mock('element-plus', () => ({ ElMessage: { warning: vi.fn() } }))
vi.mock('@/i18n', () => ({ default: { global: { t: (key, vars) => key + (vars?.name || '') } } }))
vi.mock('@/stores/user', () => ({ useUserStore: () => ({ isLoggedIn: false }) }))
const now = 1800000000000
const row = { id: '1', name: '汤', step: 0, end: now + 30000, left: 0, at: now }
describe('厨房多任务', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(now)
    const target = { addEventListener: vi.fn(), isSecureContext: true }
    vi.stubGlobal('window', target)
    vi.stubGlobal('document', { ...target, hidden: true })
    vi.stubGlobal('localStorage', { getItem: () => null, setItem: vi.fn(), removeItem: vi.fn() })
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })
  it('到点、运行、暂停排序，过期或损坏任务不显示', () => {
    const due = { ...row, id: '2', end: now }
    const paused = { ...row, id: '3', end: 0, left: 15 }
    expect(orderedDishes([paused, row, due, null, { ...row, at: now - 604800001 }], now)).toEqual([due, row, paused])
  })
  it('多菜询问不触发翻步和计时', () => {
    for (const q of ['哪个菜快好了', '哪道菜该处理了', '有哪些菜在计时', 'which dish is next'])
      expect(cookCommand(q)).toEqual({ action: 'dishes' })
    expect(cookCommand('别问哪个菜快好了')).toBeNull()
  })
  it('后台运行，暂停或取消一道菜不影响其他菜，恢复前台不重发', async () => {
    const showNotification = vi.fn()
    vi.stubGlobal('Notification', { permission: 'granted' })
    vi.stubGlobal('navigator', { serviceWorker: { getRegistration: async () => ({ showNotification }) } })
    const state = { owner: 0, step: 1, end: now + 30000, left: 0 }
    const rice = { id: 2, name: '饭' }
    const fish = { id: 3, name: '鱼' }
    trackDish(row, state)
    trackDish(rice, state)
    trackDish(fish, state)
    trackDish(fish, null)
    trackDish(rice, { ...state, end: 0, left: 25 })
    await vi.advanceTimersByTimeAsync(35000)
    expect(showNotification).toHaveBeenCalledTimes(1)
    expect(showNotification.mock.calls[0][1].body).toContain('汤')
    expect(dishList().map((x) => x.id)).toEqual(['1', '2'])
    trackDish(row, state)
    trackDish(rice, { ...state, end: Date.now() + 25000 })
    await vi.advanceTimersByTimeAsync(26000)
    expect(showNotification).toHaveBeenCalledTimes(2)
    expect(showNotification.mock.calls[1][1].body).toContain('饭')
  })
})
