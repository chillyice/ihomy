import { afterEach, describe, expect, it, vi } from 'vitest'
import { privacyMessages } from '../views/privacyMessages'
import { exportArchive } from '../../store/archive'
import { readSecret, writeSecret } from '../../store/receipt'

const platform = vi.hoisted(() => ({ value: 'web' }))
const files = vi.hoisted(() => ({ writeFile: vi.fn(), appendFile: vi.fn(), deleteFile: vi.fn() }))
const share = vi.hoisted(() => vi.fn())
const secure = vi.hoisted(() => new Map())
vi.mock('@capacitor/core', () => ({ Capacitor: { isNativePlatform: () => platform.value !== 'web' } }))
vi.mock('@capacitor/filesystem', () => ({ Filesystem: files, Directory: { Cache: 'CACHE' } }))
vi.mock('@capacitor/share', () => ({ Share: { share } }))
vi.mock('@aparajita/capacitor-secure-storage', () => ({
  SecureStorage: { get: (k) => secure.get(k), set: (k, v) => secure.set(k, v), remove: (k) => secure.delete(k) },
}))
vi.mock('@/api/request', () => ({ ensureFreshToken: vi.fn() }))
vi.mock('@/stores/user', () => ({ useUserStore: () => ({ token: 'standard-session' }) }))

afterEach(() => {
  vi.clearAllMocks()
  vi.unstubAllGlobals()
  platform.value = 'web'
})

describe('common privacy center', () => {
  it('describes the standard account in both locales', () => {
    const zh = privacyMessages('zh-CN')
    const en = privacyMessages('en')
    expect(Object.keys(en)).toEqual(Object.keys(zh))
    expect(zh.impact).toContain('家庭账本')
    expect(en.impact).not.toContain('Store account')
    expect(en.revoke).toContain('family safety')
  })
  it.each(['ios', 'android'])('uses secure storage and native ZIP sharing on %s', async (name) => {
    platform.value = name
    await writeSecret('receipt', 'test-receipt')
    expect(await readSecret('receipt')).toBe('test-receipt')
    await writeSecret('receipt', null)
    expect(await readSecret('receipt')).toBeFalsy()
    files.writeFile.mockResolvedValue({ uri: 'file:///test.zip' })
    const fetcher = vi
      .fn()
      .mockResolvedValue(new Response(new Uint8Array([80, 75, 1, 2]), { headers: { 'Content-Type': 'application/zip' } }))
    vi.stubGlobal('fetch', fetcher)
    await exportArchive('password')
    expect(fetcher.mock.calls[0][1].headers.Authorization).toBe('Bearer standard-session')
    expect(share).toHaveBeenCalledWith({ files: ['file:///test.zip'] })
    expect(files.deleteFile).toHaveBeenCalledOnce()
  })
  it('avoids downloading error responses and keeps receipt lookup after sign out', async () => {
    const storage = new Map()
    vi.stubGlobal('localStorage', {
      getItem: (k) => storage.get(k),
      setItem: (k, v) => storage.set(k, v),
      removeItem: (k) => storage.delete(k),
    })
    await writeSecret('receipt', 'ticket')
    expect(await readSecret('receipt')).toBe('ticket')
    await writeSecret('receipt', null)
    expect(storage.size).toBe(0)
    vi.stubGlobal('fetch', async () => Response.json({ code: 403 }))
    await expect(exportArchive('bad')).rejects.toThrow('export')
    expect(share).not.toHaveBeenCalled()
  })
})
