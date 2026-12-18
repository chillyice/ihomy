import { beforeEach, describe, expect, it, vi } from 'vitest'
import { reactive } from 'vue'
import { healthApi } from '@/api'
import { ensureFreshToken } from '@/api/request'
import { isIOSApp } from '@/utils/platform'
import { IhomyHealth } from './health'
import {
  appleHealthStatus,
  disableAppleHealthAuto,
  enableAppleHealthAuto,
  installAppleHealthBridge,
  requestAppleHealthAccess,
  syncAppleHealthNow,
} from './appleHealth'

vi.mock('@/api', () => ({ healthApi: { createToken: vi.fn(), revokeToken: vi.fn() } }))
vi.mock('@/api/request', () => ({ ensureFreshToken: vi.fn() }))
vi.mock('@/utils/platform', () => ({ isIOSApp: vi.fn() }))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
vi.mock('./health', () => ({
  IhomyHealth: {
    setAccount: vi.fn(),
    isAvailable: vi.fn(),
    lastSync: vi.fn(),
    requestPermissions: vi.fn(),
    sync: vi.fn(),
    clearAutoSync: vi.fn(),
    setAutoSync: vi.fn(),
  },
}))

const token = (sub) => 'test.' + btoa(JSON.stringify({ sub: String(sub) })) + '.test'
let user

beforeEach(() => {
  vi.resetAllMocks()
  user = reactive({ isLoggedIn: true, userInfo: { id: 21 }, token: token(21) })
  isIOSApp.mockReturnValue(true)
  IhomyHealth.setAccount.mockResolvedValue({})
  IhomyHealth.isAvailable.mockResolvedValue({ available: true, status: 'OK' })
  IhomyHealth.lastSync.mockResolvedValue({ requested: false, auto: false, at: 0 })
  healthApi.createToken.mockResolvedValue({ id: 8, token: 'hk_test' })
  healthApi.revokeToken.mockResolvedValue({})
})

describe('Apple Health', () => {
  it('only installs the account watcher in the iOS app', () => {
    isIOSApp.mockReturnValue(false)
    expect(installAppleHealthBridge()).toBeUndefined()
    expect(IhomyHealth.setAccount).not.toHaveBeenCalled()
  })

  it('clears the previous owner immediately on sign-out and inconsistent credentials', () => {
    const stop = installAppleHealthBridge()
    user.token = token(22)
    user.userInfo.id = 22
    user.isLoggedIn = false
    stop()
    expect(IhomyHealth.setAccount.mock.calls.map(([p]) => p.ownerId)).toEqual(['21', '', '22', ''])
    expect(IhomyHealth.requestPermissions).not.toHaveBeenCalled()
  })

  it('checks status without showing the permission sheet and retains the signature error', async () => {
    IhomyHealth.isAvailable.mockResolvedValue({ available: false, status: 'MISSING_ENTITLEMENT' })
    expect(await appleHealthStatus()).toMatchObject({ available: false, status: 'MISSING_ENTITLEMENT' })
    expect(IhomyHealth.lastSync).toHaveBeenCalledWith({ ownerId: '21' })
    expect(IhomyHealth.requestPermissions).not.toHaveBeenCalled()
  })

  it('handles an old shell with no HealthKit plugin', async () => {
    IhomyHealth.isAvailable.mockRejectedValue(new Error('not implemented'))
    IhomyHealth.lastSync.mockRejectedValue(new Error('not implemented'))
    expect(await appleHealthStatus()).toMatchObject({ available: false, status: 'UNAVAILABLE', last: null })
  })

  it('opening the permission sheet never implies read access or starts uploading', async () => {
    IhomyHealth.requestPermissions.mockResolvedValue({ requested: true })
    await requestAppleHealthAccess()
    expect(IhomyHealth.requestPermissions).toHaveBeenCalledWith({ ownerId: '21' })
    expect(IhomyHealth.sync).not.toHaveBeenCalled()
    expect(healthApi.createToken).not.toHaveBeenCalled()
  })

  it('manual sync passes the refreshed login token and seven days, accepting an empty summary', async () => {
    user.token = token(21) + '-old'
    ensureFreshToken.mockImplementation(async () => {
      user.token = token(21)
    })
    IhomyHealth.sync.mockResolvedValue({ ok: true, requests: 0 })
    expect(await syncAppleHealthNow()).toEqual({ ok: true, requests: 0 })
    expect(IhomyHealth.sync).toHaveBeenCalledWith({ token: token(21), ownerId: '21', days: 7 })
    expect(healthApi.createToken).not.toHaveBeenCalled()
  })

  it('rejects a user change during renewal and never hands off a different login token', async () => {
    ensureFreshToken.mockImplementation(async () => {
      user.userInfo.id = 22
      user.token = token(22)
    })
    await expect(syncAppleHealthNow()).rejects.toThrow('LOGIN_REQUIRED')
    expect(IhomyHealth.sync).not.toHaveBeenCalled()
  })

  it('keeps auto-sync credentials separate and revokes them on disable', async () => {
    IhomyHealth.setAutoSync.mockResolvedValue({ auto: true })
    await enableAppleHealthAuto('Apple Health')
    expect(IhomyHealth.setAutoSync).toHaveBeenCalledWith({ ownerId: '21', enabled: true, token: 'hk_test', tokenId: '8' })
    IhomyHealth.clearAutoSync.mockResolvedValue({ ownerId: '21', auto: false, tokenId: '8' })
    await disableAppleHealthAuto()
    expect(IhomyHealth.clearAutoSync).toHaveBeenCalledWith({ ownerId: '21' })
    expect(healthApi.revokeToken).toHaveBeenCalledWith('8')
  })

  it('rolls back the new token if saving on device fails', async () => {
    IhomyHealth.setAutoSync.mockRejectedValue(new Error('UNAVAILABLE'))
    await expect(enableAppleHealthAuto('Apple Health')).rejects.toThrow('UNAVAILABLE')
    expect(healthApi.revokeToken).toHaveBeenCalledWith(8)
  })

  it('does not request another revocation when the server already revoked the same token', async () => {
    IhomyHealth.clearAutoSync.mockResolvedValue({ ownerId: '21', auto: false, tokenId: '8' })
    await disableAppleHealthAuto(8)
    expect(healthApi.revokeToken).not.toHaveBeenCalled()
  })

  it('never sends revocation to another account', async () => {
    IhomyHealth.clearAutoSync.mockResolvedValue({ ownerId: '22', auto: false, tokenId: '9' })
    await disableAppleHealthAuto()
    expect(healthApi.revokeToken).not.toHaveBeenCalled()
  })
})
