import { describe, it, expect, vi, beforeEach } from 'vitest'

// 拦截器行为用例:store/router/提示全打桩,http 走假 adapter,只验"发出去的请求长什么样"
const store = vi.hoisted(() => ({ token: '', refreshToken: '', refresh: vi.fn(), logout: vi.fn() }))
vi.mock('@/stores/user', () => ({ useUserStore: () => store }))
vi.mock('@/router', () => ({
  default: { currentRoute: { value: { meta: {}, fullPath: '/home' } }, push: vi.fn(), replace: vi.fn() },
}))
vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), warning: vi.fn() } }))

const { default: request } = await import('./request')
import { ElMessage } from 'element-plus'

const token = (expOffsetSec) => {
  const seg = (o) => Buffer.from(JSON.stringify(o)).toString('base64url')
  return `${seg({ alg: 'HS512', typ: 'JWT' })}.${seg({ sub: '6', exp: Math.floor(Date.now() / 1000) + expOffsetSec })}.sig`
}
const EXPIRED = token(-60) // access token 已过期
const VALID = token(3600) // 未过期
const VALID2 = token(7200) // 续期后的新令牌
const REFRESH_OK = token(7 * 86400) // 刷新令牌仍在有效期

// 假 adapter:记录每次真正发出的请求,直接回成功响应
let sent = []
const okAdapter = async (config) => {
  sent.push({ url: config.url, auth: config.headers?.Authorization })
  return { data: { code: 0, message: 'success', data: {} }, status: 200, statusText: 'OK', headers: {}, config }
}
request.defaults.adapter = okAdapter

// 网络层失败(没拿到任何响应):断网/连接被拒
const offlineAdapter = async () => {
  const err = new Error('Network Error')
  err.code = 'ERR_NETWORK'
  throw err
}

beforeEach(() => {
  sent = []
  request.defaults.adapter = okAdapter
  ElMessage.error.mockClear()
  ElMessage.warning.mockClear()
  store.token = ''
  store.refreshToken = ''
  store.refresh.mockReset()
  store.logout.mockReset()
  // 续期成功:以新令牌替换过期令牌(与 stores/user.js 的 setToken 行为一致)
  store.refresh.mockImplementation(async () => {
    store.token = VALID
  })
})

describe('请求预检续期', () => {
  it('access token 已过期且刷新令牌有效:先续期,再用新令牌发出', async () => {
    store.token = EXPIRED
    store.refreshToken = REFRESH_OK
    await request.get('/public/weather')
    expect(store.refresh).toHaveBeenCalledTimes(1)
    expect(sent).toHaveLength(1)
    expect(sent[0].auth).toBe(`Bearer ${VALID}`)
  })

  it('并发请求共享同一次续期', async () => {
    store.token = EXPIRED
    store.refreshToken = REFRESH_OK
    await Promise.all([request.get('/public/weather'), request.get('/public/sun-info'), request.get('/public/feed')])
    expect(store.refresh).toHaveBeenCalledTimes(1)
    expect(sent.map((s) => s.auth)).toEqual([`Bearer ${VALID}`, `Bearer ${VALID}`, `Bearer ${VALID}`])
  })

  it('刷新令牌也过期:不尝试续期(会话真的没了,按未登录发出去)', async () => {
    store.token = EXPIRED
    store.refreshToken = token(-60)
    await request.get('/public/weather')
    expect(store.refresh).not.toHaveBeenCalled()
    expect(sent).toHaveLength(1)
  })

  it('认证类端点自身不预检(避免续期递归触发自己)', async () => {
    store.token = EXPIRED
    store.refreshToken = REFRESH_OK
    await request.post('/auth/refresh', { refreshToken: REFRESH_OK })
    expect(store.refresh).not.toHaveBeenCalled()
  })

  it('令牌仍在有效期:不续期,原样发出', async () => {
    store.token = VALID
    store.refreshToken = REFRESH_OK
    await request.get('/public/weather')
    expect(store.refresh).not.toHaveBeenCalled()
    expect(sent[0].auth).toBe(`Bearer ${VALID}`)
  })

  it('续期失败不阻断请求:按现状发出,由响应侧原有流程收尾', async () => {
    store.token = EXPIRED
    store.refreshToken = REFRESH_OK
    store.refresh.mockRejectedValue(new Error('refresh failed'))
    await request.get('/public/weather')
    expect(sent).toHaveLength(1)
  })

  it('/auth/widget-token 等需登录端点也参与预检续期,不因过期令牌被拒后登出', async () => {
    store.token = EXPIRED
    store.refreshToken = REFRESH_OK
    await request.post('/auth/widget-token')
    expect(store.refresh).toHaveBeenCalledTimes(1)
    expect(sent).toHaveLength(1)
    expect(sent[0].auth).toBe(`Bearer ${VALID}`)
    expect(store.logout).not.toHaveBeenCalled()
  })
})

describe('业务码 401 续期重放', () => {
  const biz401 = (config) => ({ data: { code: 401, message: '未登录' }, status: 200, statusText: 'OK', headers: {}, config })
  const ok = (data, config) => ({ data: { code: 0, message: 'success', data }, status: 200, statusText: 'OK', headers: {}, config })

  it('HTTP 200 + 业务码 401:先续期重放一次,不直接登出', async () => {
    store.token = VALID
    store.refreshToken = REFRESH_OK
    store.refresh.mockImplementation(async () => {
      store.token = VALID2
    })
    let calls = 0
    request.defaults.adapter = async (config) => {
      sent.push({ url: config.url, auth: config.headers?.Authorization })
      calls++
      return calls === 1 ? biz401(config) : ok({ ok: true }, config)
    }
    await expect(request.post('/auth/widget-token')).resolves.toEqual({ ok: true })
    expect(store.refresh).toHaveBeenCalledTimes(1)
    expect(sent.map((s) => s.auth)).toEqual([`Bearer ${VALID}`, `Bearer ${VALID2}`])
    expect(store.logout).not.toHaveBeenCalled()
  })

  it('请求发出后令牌已被其他请求续期:直接携当前令牌重放,不重复续期', async () => {
    store.token = VALID
    store.refreshToken = REFRESH_OK
    let calls = 0
    request.defaults.adapter = async (config) => {
      sent.push({ url: config.url, auth: config.headers?.Authorization })
      calls++
      if (calls === 1) {
        store.token = VALID2 // 模拟并发请求完成续期
        return biz401(config)
      }
      return ok({}, config)
    }
    await request.get('/auth/families')
    expect(store.refresh).not.toHaveBeenCalled()
    expect(sent.map((s) => s.auth)).toEqual([`Bearer ${VALID}`, `Bearer ${VALID2}`])
    expect(store.logout).not.toHaveBeenCalled()
  })

  it('续期后仍是业务码 401:判定会话失效并登出(仅重放一次)', async () => {
    store.token = VALID
    store.refreshToken = REFRESH_OK
    store.refresh.mockImplementation(async () => {
      store.token = VALID2
    })
    let calls = 0
    request.defaults.adapter = async (config) => {
      calls++
      return biz401(config)
    }
    await expect(request.get('/auth/families')).rejects.toMatchObject({ code: 401 })
    expect(calls).toBe(2)
    expect(store.logout).toHaveBeenCalledTimes(1)
  })

  it('刷新令牌端点自身被拒(业务码 401)才直接登出,不递归续期', async () => {
    store.token = VALID
    store.refreshToken = REFRESH_OK
    request.defaults.adapter = async (config) => biz401(config)
    await expect(request.post('/auth/refresh', { refreshToken: REFRESH_OK })).rejects.toMatchObject({ code: 401 })
    expect(store.refresh).not.toHaveBeenCalled()
    expect(store.logout).toHaveBeenCalledTimes(1)
  })
})

describe('连不上网的提示节奏', () => {
  it('单次连不上不弹提示,请求照常失败', async () => {
    request.defaults.adapter = offlineAdapter
    await expect(request.get('/public/weather')).rejects.toThrow('Network Error')
    expect(ElMessage.error).not.toHaveBeenCalled()
    expect(ElMessage.warning).not.toHaveBeenCalled()
  })

  it('主动取消的请求不弹提示,也不计入断网次数', async () => {
    request.defaults.adapter = async () => {
      const err = new Error('canceled')
      err.code = 'ERR_CANCELED'
      throw err
    }
    await expect(request.get('/public/weather')).rejects.toThrow('canceled')
    expect(ElMessage.error).not.toHaveBeenCalled()
    expect(ElMessage.warning).not.toHaveBeenCalled()
  })

  it('拿到 HTTP 响应(含 5xx)仍按原有方式提示', async () => {
    request.defaults.adapter = async (config) => {
      const err = new Error('Request failed with status code 500')
      err.config = config
      err.response = { status: 500, headers: {}, data: { code: 500, message: '服务器开小差了' } }
      throw err
    }
    await expect(request.get('/public/weather')).rejects.toThrow('500')
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
    expect(ElMessage.warning).not.toHaveBeenCalled()
  })
})

it('routes only account restrictions to self-service without logging out', async () => {
  const { default: router } = await import('@/router')
  store.token = VALID
  store.isLoggedIn = true
  request.defaults.adapter = async (config) => {
    throw Object.assign(new Error('restricted'), { config, response: { status: 403, data: { code: 40321 } } })
  }
  await expect(request.get('/album/list')).rejects.toThrow('restricted')
  expect(router.replace).toHaveBeenCalledWith({ name: 'Settings', query: { tab: 'privacy' } })
  expect(store.logout).not.toHaveBeenCalled()
  router.currentRoute.value.name = 'Settings'
  router.currentRoute.value.query = { tab: 'privacy' }
  await expect(request.get('/home/feed')).rejects.toThrow('restricted')
  expect(router.replace).toHaveBeenCalledTimes(1)
  delete router.currentRoute.value.name
  delete router.currentRoute.value.query
  delete store.isLoggedIn
})

it('requests the privacy dialog on 40322 without ending the session', async () => {
  const dispatchEvent = vi.fn()
  vi.stubGlobal('window', { dispatchEvent })
  try {
    store.token = VALID
    request.defaults.adapter = async (config) => {
      throw Object.assign(new Error('agreement'), { config, response: { status: 403, data: { code: 40322 } } })
    }
    await expect(request.get('/album/list')).rejects.toThrow('agreement')
    expect(dispatchEvent).toHaveBeenCalledWith(expect.objectContaining({ type: 'ihomy:privacy-required' }))
    expect(store.logout).not.toHaveBeenCalled()
  } finally {
    vi.unstubAllGlobals()
  }
})
