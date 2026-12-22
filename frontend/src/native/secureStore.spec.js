import { beforeEach, describe, expect, it, vi } from 'vitest'

const state = vi.hoisted(() => ({
  native: true,
  secure: new Map(),
  delayOnce: null,
}))

vi.mock('@/utils/platform', () => ({ isNativeApp: () => state.native }))
vi.mock('@aparajita/capacitor-secure-storage', () => ({
  KeychainAccess: { afterFirstUnlock: 2 },
  SecureStorage: {
    get: async (key) => (state.secure.has(key) ? state.secure.get(key) : null),
    set: async (key, value) => {
      if (state.delayOnce) {
        const gate = state.delayOnce
        state.delayOnce = null
        await gate.promise
      }
      state.secure.set(key, value)
    },
    remove: async (key) => {
      const had = state.secure.has(key)
      state.secure.delete(key)
      return had
    },
  },
}))

const { readTokens, writeTokens, clearTokens, readSavedCredentials, saveCredentials, clearSavedCredentials } = await import('./secureStore')

let local
beforeEach(() => {
  state.native = true
  state.secure.clear()
  state.delayOnce = null
  local = new Map()
  vi.stubGlobal('localStorage', {
    getItem: (k) => (local.has(k) ? local.get(k) : null),
    setItem: (k, v) => local.set(k, v),
    removeItem: (k) => local.delete(k),
  })
})

describe('原生令牌安全存储', () => {
  it('令牌以单个会话键原子写入,读取时还原 token 与 refreshToken', async () => {
    await writeTokens('access-1', 'refresh-1')
    expect(state.secure.get('ihomy_session')).toBe(JSON.stringify({ token: 'access-1', refreshToken: 'refresh-1' }))
    expect(state.secure.has('token')).toBe(false)
    expect(state.secure.has('refreshToken')).toBe(false)
    expect(local.size).toBe(0)
    expect(await readTokens()).toEqual({ token: 'access-1', refreshToken: 'refresh-1' })
  })

  it('兼容读取旧版双键,并在下次写入时清理旧键', async () => {
    state.secure.set('token', 'legacy-access')
    state.secure.set('refreshToken', 'legacy-refresh')
    expect(await readTokens()).toEqual({ token: 'legacy-access', refreshToken: 'legacy-refresh' })
    await writeTokens('new-access', 'new-refresh')
    expect(state.secure.has('token')).toBe(false)
    expect(state.secure.has('refreshToken')).toBe(false)
    expect(await readTokens()).toEqual({ token: 'new-access', refreshToken: 'new-refresh' })
  })

  it('写入与清理串行执行:在途写入不会晚于登出清理落盘把旧令牌复活', async () => {
    let release
    state.delayOnce = { promise: new Promise((resolve) => (release = resolve)) }
    const writing = writeTokens('stale-access', 'stale-refresh')
    const clearing = clearTokens()
    await Promise.resolve()
    expect(state.secure.has('ihomy_session')).toBe(false)
    release()
    await Promise.all([writing, clearing])
    expect(state.secure.size).toBe(0)
    expect(await readTokens()).toBeNull()
  })

  it('连续两次写入按调用顺序落盘,不会乱序覆盖成旧令牌', async () => {
    let release
    state.delayOnce = { promise: new Promise((resolve) => (release = resolve)) }
    const first = writeTokens('access-1', 'refresh-1')
    const second = writeTokens('access-2', 'refresh-2')
    release()
    await Promise.all([first, second])
    expect(await readTokens()).toEqual({ token: 'access-2', refreshToken: 'refresh-2' })
  })

  it('Keystore 不可用时回退 localStorage', async () => {
    local.set('token', 'fallback-access')
    local.set('refreshToken', 'fallback-refresh')
    expect(await readTokens()).toEqual({ token: 'fallback-access', refreshToken: 'fallback-refresh' })
  })
})

describe('原生记住密码', () => {
  it('凭据只写安全存储,可读取与清除', async () => {
    await saveCredentials('user@example.com', 'secret-1')
    expect(local.size).toBe(0)
    expect(await readSavedCredentials()).toEqual({ email: 'user@example.com', password: 'secret-1' })
    await saveCredentials('user@example.com', 'secret-2')
    expect(await readSavedCredentials()).toEqual({ email: 'user@example.com', password: 'secret-2' })
    await clearSavedCredentials()
    expect(await readSavedCredentials()).toBeNull()
  })

  it('Web 端不读写凭据', async () => {
    state.native = false
    await saveCredentials('user@example.com', 'secret')
    expect(state.secure.size).toBe(0)
    expect(await readSavedCredentials()).toBeNull()
  })
})
