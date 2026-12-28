import { beforeEach, describe, expect, it, vi } from 'vitest'
import { reactive } from 'vue'
import { healthApi } from '@/api'
import { IhomyHealth, installHealthBridge, setHealthAutoSync, syncHealthNow } from './health'

vi.mock('@capacitor/core', () => ({
  registerPlugin: () => ({
    groupStatus: vi.fn(),
    sync: vi.fn(),
    clearAutoSync: vi.fn(),
    setAutoSync: vi.fn(),
  }),
}))
vi.mock('@/api', () => ({ healthApi: { createToken: vi.fn(), revokeToken: vi.fn(), ping: vi.fn() } }))
vi.mock('@/utils/platform', () => ({ isAndroidApp: () => true }))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
let user
beforeEach(() => {
  vi.resetAllMocks()
  user = reactive({ isLoggedIn: true, userInfo: { id: 3 }, token: 'access' })
  IhomyHealth.groupStatus.mockResolvedValue({ granted: ['SLEEP'] })
  IhomyHealth.clearAutoSync.mockResolvedValue({})
  IhomyHealth.setAutoSync.mockResolvedValue({ auto: true })
  healthApi.createToken.mockResolvedValue({ id: 9, token: 'hk_example' })
  healthApi.revokeToken.mockResolvedValue({})
})
describe('Android health bridge', () => {
  it('does not issue credentials or upload when access is denied', async () => {
    IhomyHealth.groupStatus.mockResolvedValue({ granted: [] })
    await expect(setHealthAutoSync(true)).rejects.toThrow('AUTH_REQUIRED')
    await expect(syncHealthNow()).rejects.toThrow('AUTH_REQUIRED')
    expect(healthApi.createToken).not.toHaveBeenCalled()
    expect(IhomyHealth.sync).not.toHaveBeenCalled()
  })
  it('uses only granted groups for manual and automatic reads', async () => {
    await syncHealthNow({ days: 7 })
    expect(IhomyHealth.sync).toHaveBeenCalledWith({ groups: ['SLEEP'], token: 'access', days: 7 })
    await setHealthAutoSync(true)
    expect(IhomyHealth.setAutoSync).toHaveBeenCalledWith({ groups: ['SLEEP'], token: 'hk_example', enabled: true })
    await setHealthAutoSync(false)
    expect(IhomyHealth.clearAutoSync).toHaveBeenCalled()
  })
  it('revokes a new credential when the scheduler fails', async () => {
    IhomyHealth.setAutoSync.mockResolvedValue({ auto: false })
    await expect(setHealthAutoSync(true)).rejects.toThrow()
    expect(healthApi.revokeToken).toHaveBeenCalledWith(9)
  })
  it('stops work if the account changes during enablement', async () => {
    await installHealthBridge()
    healthApi.createToken.mockImplementation(async () => {
      user.userInfo = { id: 4 }
      return { id: 9, token: 'hk_example' }
    })
    await expect(setHealthAutoSync(true)).rejects.toThrow('LOGIN_REQUIRED')
    expect(IhomyHealth.setAutoSync).not.toHaveBeenCalled()
    expect(IhomyHealth.clearAutoSync).toHaveBeenCalled()
  })
})
