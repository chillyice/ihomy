// 令牌安全存储(仅原生壳):token / refreshToken 落系统安全存储(Android Keystore / iOS Keychain),
// localStorage 只放非敏感的 userInfo。插件按需 import,进不了首屏包。
import { isNativeApp } from '@/utils/platform'

// 会话令牌存单个键:一次写入原子落盘,避免 token 与 refreshToken 分两次写时被挂起/打断出现旧新混配
const SESSION_KEY = 'ihomy_session'
// 旧版双键,仅用于向上兼容读取与清理
const TOKEN_KEY = 'token'
const REFRESH_KEY = 'refreshToken'
// 原生 App「记住密码」:账号密码存系统安全存储,不落 localStorage
const CREDENTIALS_KEY = 'ihomy_login_credentials'

// 插件代理对象本身带 then(方法未实现时抛错),绝不能作为 promise 的 resolution value 返回:
// Promise 会把它当 thenable 采纳,直接以 "SecureStorage.then() is not implemented" 失败。
// 所以只在回调里给模块级变量赋值,函数返回 undefined。
let storeApi = null
let keychainAccess
let storeLoading = null

function loadStore() {
  if (!storeLoading) {
    storeLoading = import('@aparajita/capacitor-secure-storage')
      .then((mod) => {
        storeApi = mod.SecureStorage
        // 允许首次解锁后后台读取(iOS 默认 whenUnlocked:锁屏状态下的后台启动读不到令牌,
        // 启动预读失败会以未登录态挂载,表现为"莫名被登出")
        keychainAccess = mod.KeychainAccess?.afterFirstUnlock
      })
      .catch((e) => {
        console.warn('[native] 安全存储不可用,退回本地缓存', e)
      })
  }
  return storeLoading
}

// 所有写/清操作串行执行:续期轮换令牌时多次写入不会乱序落盘,
// 登出的清理也不会被在途的旧写入反超而把旧令牌复活
let queue = Promise.resolve()
function enqueue(task) {
  const run = queue.then(task, task)
  queue = run.catch(() => {})
  return run
}

// 插件 get 会把字符串再 JSON.parse 一次:返回对象或字符串都兼容
function parseStored(raw) {
  if (raw === null || raw === undefined) return null
  if (typeof raw !== 'string') return raw
  try {
    return JSON.parse(raw)
  } catch {
    return null
  }
}

async function readStoredSession() {
  const raw = await storeApi.get(SESSION_KEY)
  const data = parseStored(raw)
  if (data && typeof data === 'object' && data.token) {
    return { token: String(data.token), refreshToken: data.refreshToken ? String(data.refreshToken) : '' }
  }
  // 旧版双键:读出来等下次轮换时迁到单键
  const token = await storeApi.get(TOKEN_KEY)
  if (!token) return null
  const refreshToken = await storeApi.get(REFRESH_KEY)
  return { token: String(token), refreshToken: refreshToken ? String(refreshToken) : '' }
}

async function clearStoredKeys() {
  const keys = [SESSION_KEY, TOKEN_KEY, REFRESH_KEY]
  // 各项独立执行:串行 try 包裹时第一个抛错会吞掉后面的清理;
  // allSettled + 回读校验保底清干净(实测登出后 refreshToken 曾残留在 Keystore)
  const results = await Promise.allSettled(keys.map((k) => storeApi.remove(k)))
  for (const r of results) {
    if (r.status === 'rejected') console.warn('[native] 安全存储清理项失败', r.reason)
  }
  const leftovers = await Promise.allSettled(keys.map((k) => storeApi.get(k)))
  const stillThere = leftovers.some((r) => r.status === 'fulfilled' && r.value)
  if (stillThere) {
    await Promise.allSettled(keys.map((k) => storeApi.remove(k)))
  }
}

async function writeStoredSession(token, refreshToken) {
  if (!token && !refreshToken) {
    await clearStoredKeys()
    return
  }
  // 以 JSON 字符串传入:插件内部会再 JSON.stringify 一次,读取时正好还原成 JSON 文本
  await storeApi.set(SESSION_KEY, JSON.stringify({ token: token || '', refreshToken: refreshToken || '' }), true, undefined, keychainAccess)
  await Promise.allSettled([storeApi.remove(TOKEN_KEY), storeApi.remove(REFRESH_KEY)])
}

/**
 * 启动时读取令牌。优先 Keystore,失败再退回 localStorage
 * (旧版本或 Keystore 异常时至少不让用户白丢登录态)。
 */
export async function readTokens() {
  if (!isNativeApp()) return null
  // 等排队中的写入/清理落定,避免读到半途状态
  await queue.catch(() => {})
  try {
    await loadStore()
    if (storeApi) {
      const session = await readStoredSession()
      if (session) return session
    }
  } catch (e) {
    console.warn('[native] 安全存储读取失败,回退本地缓存', e)
  }
  const token = localStorage.getItem(TOKEN_KEY)
  if (!token) return null
  return { token, refreshToken: localStorage.getItem(REFRESH_KEY) || '' }
}

/** 写入/轮换令牌;成功后清掉 localStorage 里的旧值 */
export function writeTokens(token, refreshToken) {
  if (!isNativeApp()) return Promise.resolve()
  return enqueue(async () => {
    try {
      await loadStore()
      if (storeApi) {
        await writeStoredSession(token, refreshToken)
        localStorage.removeItem(TOKEN_KEY)
        localStorage.removeItem(REFRESH_KEY)
        return
      }
    } catch (e) {
      console.warn('[native] 安全存储写入失败,退回本地缓存', e)
    }
    // Keystore 不可用(极老设备/系统异常)时退回 localStorage,保证能继续用
    localStorage.setItem(TOKEN_KEY, token || '')
    localStorage.setItem(REFRESH_KEY, refreshToken || '')
  })
}

/** 登出清空两处(Keystore + 残留 localStorage) */
export function clearTokens() {
  if (!isNativeApp()) return Promise.resolve()
  return enqueue(async () => {
    try {
      await loadStore()
      if (storeApi) await clearStoredKeys()
    } catch (e) {
      console.warn('[native] 安全存储清理失败', e)
    }
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(REFRESH_KEY)
  })
}

/** 读取原生 App 保存的登录账号密码(仅安全存储,永不落 localStorage) */
export async function readSavedCredentials() {
  if (!isNativeApp()) return null
  await queue.catch(() => {})
  try {
    await loadStore()
    if (!storeApi) return null
    const data = parseStored(await storeApi.get(CREDENTIALS_KEY))
    if (!data || typeof data !== 'object') return null
    const email = typeof data.email === 'string' ? data.email : ''
    const password = typeof data.password === 'string' ? data.password : ''
    return email && password ? { email, password } : null
  } catch (e) {
    return null
  }
}

/** 原生 App「记住密码」:登录成功后写入安全存储 */
export function saveCredentials(email, password) {
  if (!isNativeApp()) return Promise.resolve()
  return enqueue(async () => {
    try {
      await loadStore()
      if (!storeApi) return
      await storeApi.set(
        CREDENTIALS_KEY,
        JSON.stringify({ email: String(email || ''), password: String(password || '') }),
        true,
        undefined,
        keychainAccess,
      )
    } catch (e) {
      console.warn('[native] 记住密码保存失败', e)
    }
  })
}

/** 取消“记住密码”/清除已保存凭据 */
export function clearSavedCredentials() {
  if (!isNativeApp()) return Promise.resolve()
  return enqueue(async () => {
    try {
      await loadStore()
      if (storeApi) await storeApi.remove(CREDENTIALS_KEY)
    } catch (e) {
      // 清理失败不影响登录流程
    }
  })
}
