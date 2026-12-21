import { beforeEach, afterEach, it, expect, vi } from 'vitest'
import { reactive, effectScope, nextTick } from 'vue'
import { useAgreement } from './useAgreement'
import { storeApi } from '@/api'
vi.mock('@/api', () => ({ storeApi: { agreement: vi.fn(), acceptAgreement: vi.fn() } }))
vi.mock('vue', async (importOriginal) => ({ ...(await importOriginal()), onBeforeUnmount: vi.fn() }))
const policy = (version) => ({ agreement: { version, edition: '1', sections: { 'zh-CN': [{}], en: [{}] } } })
let scope, user
beforeEach(() => {
  vi.stubGlobal('window', new EventTarget())
  vi.resetAllMocks()
  scope = effectScope()
  user = reactive({ isLoggedIn: true, userInfo: { id: 5 } })
})
afterEach(() => {
  scope.stop()
  vi.unstubAllGlobals()
})
it('checks in the background and blocks only when the current version is unaccepted', async () => {
  storeApi.agreement
    .mockResolvedValueOnce({ userId: 5, accepted: false, policy: policy('old') })
    .mockResolvedValue({ userId: 5, accepted: false, policy: policy('new') })
  const gate = scope.run(() => useAgreement(user))
  expect(gate.locked).toBe(false)
  await nextTick()
  expect(gate.locked).toBe(true)
  storeApi.acceptAgreement.mockRejectedValueOnce(new Error('stale'))
  await gate.accept('old')
  expect(gate.policy.agreement.version).toBe('new')
  await gate.accept('old')
  expect(storeApi.acceptAgreement).toHaveBeenCalledTimes(1)
  expect(gate.locked).toBe(true)
  await gate.accept('new')
  expect(gate.locked).toBe(false)
  window.dispatchEvent(new Event('ihomy:privacy-required'))
  await nextTick()
  expect(gate.locked).toBe(true)
})
it('ignores a previous login, stays usable on failure and rechecks on demand', async () => {
  let finish
  storeApi.agreement
    .mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    .mockRejectedValueOnce(new Error('offline'))
  const gate = scope.run(() => useAgreement(user))
  user.isLoggedIn = false
  expect(gate.locked).toBe(false)
  user.userInfo.id = 6
  user.isLoggedIn = true
  finish({ userId: 5, accepted: true, policy: policy('old') })
  await nextTick()
  expect(gate.failed).toBe(true)
  expect(gate.locked).toBe(false)
  storeApi.agreement.mockResolvedValueOnce({ userId: 6, accepted: true, policy: policy('new') })
  await gate.reload()
  expect(gate.locked).toBe(false)
  window.dispatchEvent(new Event('ihomy:privacy-required'))
  expect(storeApi.agreement).toHaveBeenCalledTimes(4)
})
it('skips guests and defers the agreement until password change is complete', async () => {
  user.isLoggedIn = false
  storeApi.agreement.mockResolvedValue({ userId: 5, accepted: false, policy: policy('current') })
  const gate = scope.run(() => useAgreement(user))
  user.mustChangePassword = true
  user.isLoggedIn = true
  expect(storeApi.agreement).not.toHaveBeenCalled()
  user.mustChangePassword = false
  expect(gate.locked).toBe(false)
  await nextTick()
  expect(gate.locked).toBe(true)
  expect(storeApi.agreement).toHaveBeenCalledOnce()
})

it('coalesces token and profile assignment into one check', async () => {
  user.isLoggedIn = false
  user.userInfo = null
  storeApi.agreement.mockResolvedValue({ userId: 8, accepted: true, policy: policy('current') })
  const gate = scope.run(() => useAgreement(user))
  user.isLoggedIn = true
  user.userInfo = { id: 8 }
  await nextTick()
  expect(storeApi.agreement).toHaveBeenCalledOnce()
  expect(gate.locked).toBe(false)
})
