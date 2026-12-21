import { describe, it, expect, vi, beforeEach } from 'vitest'
import { household, restored } from './kitchenTimer'
import { saveDraft, takeDraft } from './shortcutDraft'
import { syncWidgetToken } from './widgets'
import { deviceZH, deviceEN } from '@/i18n/deviceMessages'
const { user, bridge, post } = vi.hoisted(() => ({
  user: { isLoggedIn: true, userInfo: { id: 5, familyId: 3 } },
  bridge: { setWidgetToken: vi.fn(), clearWidgetToken: vi.fn(async () => {}) },
  post: vi.fn(),
}))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
vi.mock('@/api/request', () => ({ default: { post } }))
vi.mock('@capacitor/core', () => ({ registerPlugin: () => bridge }))
vi.mock('@capacitor/local-notifications', () => ({ LocalNotifications: {} }))
vi.mock('@capacitor/app', () => ({ App: {} }))
vi.mock('element-plus', () => ({ ElMessage: {} }))
vi.mock('./device', () => ({ deviceBridge: bridge }))
vi.mock('./haptics', () => ({ play: vi.fn() }))
vi.mock('@/i18n', () => ({ default: { global: { t: (k) => k } } }))
beforeEach(() => {
  user.userInfo = { id: 5, familyId: 3 }
  user.isLoggedIn = true
  vi.clearAllMocks()
})
describe('native household isolation', () => {
  it('restores a running timer only in the same household', () => {
    const raw = JSON.stringify({ owner: household(user), end: 400 })
    expect(restored(raw, '5:3', 100)).toBe(400)
    expect(restored(raw, '5:4', 100)).toBe(0)
    expect(restored(raw, '6:3', 100)).toBe(0)
    expect(restored(raw, '5:3', 400)).toBe(0)
    expect(restored('bad', '5:3', 100)).toBe(0)
  })
  it('discards late widget responses on family switch', async () => {
    post.mockResolvedValueOnce({ refreshToken: 'old' })
    const pending = syncWidgetToken()
    user.userInfo.familyId = 6
    expect(await pending).toBe('stale')
    expect(bridge.setWidgetToken).not.toHaveBeenCalled()
  })
  it('passes the correct scope and revokes on logout', async () => {
    post.mockResolvedValueOnce({ refreshToken: 'valid' })
    await syncWidgetToken()
    expect(bridge.setWidgetToken).toHaveBeenCalledWith({ scope: '5:3', token: 'valid' })
    user.isLoggedIn = false
    expect(await syncWidgetToken()).toBe('cleared')
    expect(bridge.clearWidgetToken).toHaveBeenCalledOnce()
  })
  it('delivers drafts only once to the correct editor and family', () => {
    saveDraft('/plan', 'test')
    expect(takeDraft('/plan')).toBe('test')
    expect(takeDraft('/plan')).toBe('')
    saveDraft('/plan', 'test')
    expect(takeDraft('/wish')).toBe('')
    saveDraft('/wish', 'milk')
    user.userInfo.familyId = 4
    expect(takeDraft('/wish')).toBe('')
  })
  it('supplies both languages', () => {
    expect(Object.keys(deviceZH)).toEqual(Object.keys(deviceEN))
    expect(Object.values(deviceEN).every(Boolean)).toBe(true)
  })
})
