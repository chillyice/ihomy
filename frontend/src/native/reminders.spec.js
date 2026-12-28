import { beforeEach, expect, it, vi } from 'vitest'

const stub = vi.hoisted(() => ({
  permission: vi.fn(),
  request: vi.fn(),
  alert: vi.fn(),
  occurrences: vi.fn(),
  report: vi.fn(),
}))
vi.mock('@capacitor/app', () => ({ App: {} }))
vi.mock('@capacitor/local-notifications', () => ({
  LocalNotifications: {
    checkPermissions: stub.permission,
    requestPermissions: stub.request,
    checkExactNotificationSetting: async () => ({ state: 'granted' }),
    getPending: async () => ({ notifications: [] }),
  },
}))
vi.mock('@/utils/overlayFeedback', () => ({ ElMessageBox: { alert: stub.alert } }))
vi.mock('@/i18n', () => ({ default: { global: { t: (key) => key } } }))
vi.mock('@/api', () => ({ scheduleApi: { occurrences: stub.occurrences }, reminderApi: {} }))
vi.mock('@/stores/user', () => ({ useUserStore: () => ({ isLoggedIn: true }) }))
vi.mock('@/utils/platform', () => ({ isIOSApp: () => false }))
vi.mock('./widgets', () => ({ reportReminderSync: stub.report }))

beforeEach(() => {
  vi.resetModules()
  vi.resetAllMocks()
  stub.request.mockResolvedValue({ display: 'denied' })
  stub.alert.mockResolvedValue(undefined)
  stub.occurrences.mockResolvedValue({ items: [] })
})

it.each([
  ['denied', 0],
  ['prompt', 1],
  ['prompt-with-rationale', 1],
])('returning from notification permission %s never starts a permission loop over a draft', async (display, requests) => {
  const { syncNotifications } = await import('./reminders')
  stub.permission.mockResolvedValue({ display })
  for (let i = 0; i < 5; i++) expect((await syncNotifications()).reason).toBe('permission')
  expect(stub.request).toHaveBeenCalledTimes(requests)
  expect(stub.alert).toHaveBeenCalledTimes(1)
  expect(stub.occurrences).not.toHaveBeenCalled()
  stub.permission.mockResolvedValue({ display: 'granted' })
  expect(await syncNotifications()).toEqual({ registered: 0, cancelled: 0 })
  expect(stub.report).toHaveBeenCalledTimes(1)
  expect(stub.occurrences).toHaveBeenCalledTimes(1)
})
