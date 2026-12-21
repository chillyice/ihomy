// axios 实例封装:统一附加 JWT、解包业务响应码、令牌过期预检续期、401 自动续期重放
import axios from 'axios'
import { useUserStore } from '@/stores/user'
import { privacyRoute, isPrivacyPanel } from '@/utils/privacyRoute'
import { isTokenExpired } from '@/utils/jwt'
import { ElMessage } from '@/utils/overlayFeedback'
import router from '@/router'
import i18n from '@/i18n'
import { rewriteAssetUrls } from '@/utils/assetUrl'
import { createNetFailGate } from '@/utils/netFailGate'
import { recordActivityWrite } from './activity'

// 基址:Web/开发走同源相对路径;Capacitor 壳内由 .env.app 注入服务端绝对地址
// (壳内页面 origin 是 https://localhost,相对路径会打到壳自己)
const request = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '/api',
  // 壳内页面 origin 是 https://localhost,接口在 https://ihomy.top 属跨源:
  // 登录/刷新靠响应的 Set-Cookie 下发 ihomy_at(私有照片/电子书/视频按它鉴权),
  // 跨源 XHR 默认不接收 Set-Cookie,不显式允许携带凭证会导致文件接口全部 403。
  // Web 端是同源请求,该开关无副作用。
  withCredentials: true,
  timeout: 15000,
})

// 刷新令牌的共享 Promise:续期的并发请求共享同一次刷新(令牌每次使用即轮换,
// 重复提交会互相判失效),全部等待刷新完成后各自携新 token 重放
let refreshPromise = null

// 共享一次续期;成功后再取 userStore.token 即为新令牌
const renewToken = (userStore) => {
  if (!refreshPromise) {
    refreshPromise = userStore.refresh().finally(() => {
      refreshPromise = null
    })
  }
  return refreshPromise
}

/**
 * 非 HTTP 通道(聊天 WS 握手/重连)的续期入口:令牌过期时走与请求拦截器同一条共享续期,
 * 避免两处并发续期把轮换中的 refresh token 用两次。返回 true 表示已换到新令牌。
 */
export async function ensureFreshToken() {
  const userStore = useUserStore()
  if (!userStore.token || !userStore.refreshToken) return false
  if (!isTokenExpired(userStore.token) || isTokenExpired(userStore.refreshToken, 0)) return false
  try {
    await renewToken(userStore)
    return true
  } catch (e) {
    return false
  }
}

// 请求拦截:登录态下自动附加 Bearer token;令牌已过期就先续期再发
request.interceptors.request.use(async (config) => {
  const userStore = useUserStore()
  // 认证类端点自身(登录/续期/登出)不预检,否则续期会递归触发自己;
  // 刷新令牌也过期说明会话是真的没了,按未登录发出去即可(不惊动登录页)
  const isAuthCall = /(^|\/)auth\//.test(config.url || '')
  if (
    !isAuthCall &&
    userStore.token &&
    userStore.refreshToken &&
    isTokenExpired(userStore.token) &&
    !isTokenExpired(userStore.refreshToken, 0)
  ) {
    // 过期令牌对公开接口表现为"未登录"且照常返回 200,不会触发下面的 401 续期 →
    // 家庭天气位置、日出日落等会静默退回游客口径(按 IP 定位),故这里先就地续期
    try {
      await renewToken(userStore)
    } catch (e) {
      // 续期失败:按现状发出去,由响应侧原有流程收尾
    }
  }
  if (userStore.token) {
    config.headers.Authorization = `Bearer ${userStore.token}`
  }
  return config
})

// 公开独立产品页没有登录页可跳，需登录的独立游戏仍沿用站内续期与登录流程。
// 续期失败就地保持未登录,不要把整页顶到 /login(壁纸场景尤其糟:墙上会变成 ihomy 登录页)
const redirectToLogin = (query) => {
  const { standalone, requiresAuth } = router.currentRoute.value.meta || {}
  if (standalone && !requiresAuth) return
  router.push(query ? { name: 'Login', query } : '/login')
}

// 「连不上网」提示闸门:单次抖动/页面加载时一批请求同时失败都静默,连续多次连不上才提示一次
const netFailGate = createNetFailGate()

// 网络层失败:一个响应都没拿到(断网/连接被拒/超时);主动取消在上面已单独静默
const isConnectFailure = (error) => !error.response

request.interceptors.response.use(
  (response) => {
    netFailGate.ok()
    const res = response.data
    if (res.code !== undefined && res.code !== 0) {
      // 5xx 级系统异常附上 tid,用户报障时可直接拿它到运维"详细日志"页检索
      const tid = response.headers?.['x-trace-id']
      if (!response.config?.isBackgroundRead?.()) {
        ElMessage.error((res.code >= 500 && tid ? `[tid:${tid}] ` : '') + (res.message || i18n.global.t('common.requestFailed')))
      }
      // 业务层 401(如 refresh token 失效):登出但仅写操作跳登录页
      if (res.code === 401) {
        const userStore = useUserStore()
        userStore.logout()
        if (response.config.method !== 'get') redirectToLogin()
      }
      return Promise.reject(res)
    }
    recordActivityWrite(response.config)
    // 成功时直接返回 data 字段,调用方无需再取 res.data
    // 壳内把 /files/... 补成服务端绝对地址(Web 端此行是恒等返回)
    if (res.data !== undefined) return rewriteAssetUrls(res.data)
    return res
  },
  async (error) => {
    const status = error.response?.status
    // 拿到了真实响应(哪怕 4xx/5xx)说明网络是通的:断网计数清零
    if (error.response) netFailGate.ok()
    if (status === 403 && error.response?.data?.code === 40322) {
      window.dispatchEvent(new Event('ihomy:privacy-required'))
      return Promise.reject(error)
    }
    if (!import.meta.env.IHOMY_IOS_STORE && status === 403 && error.response?.data?.code === 40321) {
      const user = useUserStore()
      if (user.isLoggedIn && !isPrivacyPanel(router.currentRoute.value)) router.replace(privacyRoute(user))
      return Promise.reject(error)
    }
    // 主动取消(切换页面/同一接口后发先至前一次被弃):静默,不算断网也不打扰用户
    if (error.code === 'ERR_CANCELED') return Promise.reject(error)
    // HTTP 401:已登录尝试续期(仅重放一次,防死循环),未登录直接跳登录页(仅写操作)
    if (status === 401 && error.config && !error.config._retried) {
      const userStore = useUserStore()
      if (!userStore.token) {
        // 未登录用户触发写操作 401 → 跳登录页带回调
        if (error.config.method !== 'get') redirectToLogin({ redirect: router.currentRoute.value.fullPath })
        return Promise.reject(error)
      }
      try {
        await renewToken(userStore)
        error.config._retried = true
        error.config.headers.Authorization = `Bearer ${userStore.token}`
        return request(error.config)
      } catch (e) {
        // 续期失败(刷新令牌也过期):登出,写操作跳登录页
        userStore.logout()
        if (error.config.method !== 'get') redirectToLogin()
        return Promise.reject(e)
      }
    }
    if (error.config?.isBackgroundRead?.()) return Promise.reject(error)
    // 连不上网:不立刻弹窗(一次抖动/首屏一批请求同时失败都静默),
    // 连续多次连不上才提示一次,提示后这一轮不再重复打扰
    if (isConnectFailure(error)) {
      if (netFailGate.fail()) ElMessage.warning(i18n.global.t('common.networkUnstable'))
      return Promise.reject(error)
    }
    const tid = error.response?.headers?.['x-trace-id']
    ElMessage.error((tid ? `[tid:${tid}] ` : '') + (error.response?.data?.message || error.message || i18n.global.t('common.networkError')))
    return Promise.reject(error)
  },
)

export default request
