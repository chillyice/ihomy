import { beforeEach, expect, it, vi } from 'vitest'
import { aiApi, assistantApi } from './index'

const { user, post, confirm } = vi.hoisted(() => ({ user: {}, post: vi.fn(), confirm: vi.fn() }))
vi.mock('@/api/request', () => ({ default: { post } }))
vi.mock('@/stores/user', () => ({ useUserStore: () => user }))
vi.mock('@/utils/assetUrl', () => ({ localFilePath: vi.fn(), serverUrl: vi.fn() }))
vi.mock('@/i18n', () => ({ default: { global: { locale: { value: 'zh' } } } }))
vi.mock('element-plus', () => ({ ElMessageBox: { confirm } }))

beforeEach(() => {
  vi.clearAllMocks()
  user.userInfo = { id: 1, familyId: 10 }
  user.isLoggedIn = true
})

it('does not upload a cancelled recording', async () => {
  confirm.mockRejectedValueOnce('cancel')
  await expect(aiApi.transcribe(new Blob())).rejects.toBe('cancel')
  expect(post).not.toHaveBeenCalled()
})

it('rejects a family switch during consent', async () => {
  confirm.mockImplementationOnce(() => {
    user.userInfo.familyId = 20
  })
  await expect(assistantApi.transcribe(new Blob())).rejects.toMatchObject({ name: 'AbortError' })
  expect(post).not.toHaveBeenCalled()
})

it('asks separately on both speech routes', async () => {
  await aiApi.transcribe(new Blob())
  await assistantApi.transcribe(new Blob())
  expect(confirm).toHaveBeenCalledTimes(2)
  expect(post.mock.calls.map(([url]) => url)).toEqual(['/ai/transcribe', '/ai/assistant/transcribe'])
})
