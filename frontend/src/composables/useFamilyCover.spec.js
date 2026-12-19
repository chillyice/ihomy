import { effectScope, nextTick, reactive, ref } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import request from '@/api/request'
import { useUserStore } from '@/stores/user'

vi.mock('@/api/request', () => ({ default: { get: vi.fn(), put: vi.fn() } }))
vi.mock('@/stores/user', () => ({ useUserStore: vi.fn() }))

const origin = 'https://ihomy.test'
const path = '/files/files/202612/cover.jpg'
const photo = new Blob(['cover'], { type: 'image/jpeg' })
let scope, user, useFamilyCover

beforeEach(async () => {
  vi.resetModules()
  vi.stubEnv('VITE_API_BASE', origin + '/api')
  vi.stubGlobal('window', { Capacitor: { platform: 'ios' } })
  user = reactive({ isLoggedIn: true, userInfo: { id: 3, familyId: 7 } })
  useUserStore.mockReturnValue(user)
  scope = effectScope()
  vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:cover')
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
  useFamilyCover = (await import('./useFamilyCover')).useFamilyCover
})

afterEach(() => {
  scope.stop()
  vi.restoreAllMocks()
  vi.resetAllMocks()
  vi.unstubAllEnvs()
  vi.unstubAllGlobals()
})

describe('family cover', () => {
  it('reads the iOS cover through the authenticated API and revokes the temporary URL on logout', async () => {
    request.get.mockResolvedValue(photo)
    const url = ref(origin + path)
    const image = scope.run(() => useFamilyCover(url))
    await nextTick()
    expect(request.get).toHaveBeenCalledWith(path, expect.objectContaining({ responseType: 'blob' }))
    expect(URL.createObjectURL).toHaveBeenCalledWith(photo)
    expect(image.value).toBe('blob:cover')
    expect(url.value).toBe(origin + path)
    user.isLoggedIn = false
    await nextTick()
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:cover')
    expect(image.value).toBe(origin + path)
    expect(request.get).toHaveBeenCalledTimes(1)
  })

  it('discards late responses when switching families and releases the current image on unmount', async () => {
    const first = Promise.withResolvers()
    request.get.mockReturnValueOnce(first.promise).mockResolvedValueOnce(photo)
    const image = scope.run(() => useFamilyCover(() => path))
    const config = request.get.mock.calls[0][1]
    user.userInfo.familyId++
    await nextTick()
    expect(config.signal.aborted).toBe(true)
    first.resolve(photo)
    await first.promise
    expect(URL.createObjectURL).toHaveBeenCalledTimes(1)
    expect(image.value).toBe('blob:cover')
    scope.stop()
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:cover')
  })

  it('keeps the placeholder on failure, empty responses and non-images', async () => {
    request.get
      .mockRejectedValueOnce(new Error('403'))
      .mockResolvedValueOnce(new Blob())
      .mockResolvedValueOnce(new Blob(['{}'], { type: 'application/json' }))
    const url = ref(path)
    const image = scope.run(() => useFamilyCover(url))
    for (const suffix of ['', '?v=2', '?v=3']) {
      url.value = path + suffix
      await nextTick()
      expect(image.value).toBe('')
    }
    expect(request.get).toHaveBeenCalledTimes(3)
    expect(URL.createObjectURL).not.toHaveBeenCalled()
  })

  it('never sends app credentials to third parties, static resources or paths outside /files/', async () => {
    const url = ref('')
    const image = scope.run(() => useFamilyCover(url))
    for (const src of [origin + '.evil.test' + path, '//cdn.test' + path, '/demo/home.svg', 'blob:local', origin + '/files/../profile']) {
      url.value = src
      await nextTick()
      expect(image.value).toBe(src)
    }
    expect(request.get).not.toHaveBeenCalled()
  })

  it.each(['android', 'web'])('keeps direct image loading on %s', (platform) => {
    window.Capacitor.platform = platform
    const image = scope.run(() => useFamilyCover(() => origin + path))
    expect(image.value).toBe(origin + path)
    expect(request.get).not.toHaveBeenCalled()
  })

  it('saves the local file path without mutating the preview and preserves removal and partial updates', async () => {
    const { familyApi } = await import('@/api')
    const form = { name: 'Home', coverImage: origin + path }
    await familyApi.update(form)
    expect(request.put).toHaveBeenCalledWith('/family', { name: 'Home', coverImage: path })
    expect(form.coverImage).toBe(origin + path)
    for (const data of [{ coverImage: '' }, { name: 'Home' }, { coverImage: 'https://cdn.test' + path }]) {
      await familyApi.update(data)
      expect(request.put).toHaveBeenLastCalledWith('/family', data)
    }
  })
})
