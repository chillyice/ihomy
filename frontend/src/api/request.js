// axios 实例封装:统一附加 JWT、解包业务响应码、令牌过期预检续期、401 自动续期重放
import axios from 'axios'
import { useUserStore } from '@/stores/user'
import { privacyRoute, isPrivacyPanel } from '@/utils/privacyRoute'
import { isHostedPage } from '@/native/hostSession'
import { isTokenExpired } from '@/utils/jwt'
import { ElMessage } from '@/utils/overlayFeedback'
import router from '@/router'
import i18n from '@/i18n'
import { rewriteAssetUrls } from '@/utils/assetUrl'
import { createNetFailGate } from '@/utils/netFailGate'
import { recordActivityWrite } from './activity'
import { prepareItemResponse } from './itemNumbers'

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
  if (!userStore.token || !isTokenExpired(userStore.token)) return false
  if (!isHostedPage && (!userStore.refreshToken || isTokenExpired(userStore.refreshToken, 0))) return false
  try {
    await renewToken(userStore)
    return true
  } catch (e) {
    return false
  }
}

// 只跳过真正不需要登录态的会话端点(登录/续期/注册/验证码/找回/登出);
// /auth/widget-token、/auth/families、/auth/family/switch、/auth/wallpaper-token、/auth/join、/auth/me
// 都依赖登录态,过期令牌照样会收到业务码 401,必须参与预检续期
const isSessionAuthCall = (url) =>
  /(^|\/)auth\/(login|refresh|register|captcha|forgot-password|reset-password|logout)(?:[/?#]|$)/.test(url || '')

// 请求拦截:登录态下自动附加 Bearer token;令牌已过期就先续期再发
request.interceptors.request.use(async (config) => {
  const userStore = useUserStore()
  // 会话类端点自身不预检(避免续期递归触发自己);
  // 刷新令牌也过期说明会话是真的没了,按未登录发出去即可(不惊动登录页)
  if (
    !isSessionAuthCall(config.url) &&
    userStore.token &&
    isTokenExpired(userStore.token) &&
    (isHostedPage || (userStore.refreshToken && !isTokenExpired(userStore.refreshToken, 0)))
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
  // 记录本次实际携带的令牌,响应 401 时可判断"是否已被其他请求续期过"
  prepareItemResponse(config)
  config._sentToken = userStore.token || ''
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

// 业务码 401 / HTTP 401 的统一收尾:先尝试续期(或复用已续期的新令牌)重放一次;
// 会话真的失效才登出,避免手机壳冷启动时 /auth/* 并发请求带着过期 access token 把有效会话踢掉
const handleUnauthorized = async (config, rejection) => {
  const userStore = useUserStore()
  const url = config?.url || ''
  const isSession = isSessionAuthCall(url)
  if (!userStore.token) {
    if (!isSession && config?.method !== 'get') redirectToLogin({ redirect: router.currentRoute.value.fullPath })
    return Promise.reject(rejection)
  }
  if (!isSession && config && !config._retried) {
    if (config._sentToken && config._sentToken !== userStore.token) {
      config._retried = true
      config.headers = config.headers || {}
      config.headers.Authorization = `Bearer ${userStore.token}`
      return request(config)
    }
    try {
      await renewToken(userStore)
      config._retried = true
      config.headers = config.headers || {}
      config.headers.Authorization = `Bearer ${userStore.token}`
      return request(config)
    } catch (e) {
      if (isHostedPage) return Promise.reject(e)
      userStore.logout()
      if (config.method !== 'get') redirectToLogin()
      return Promise.reject(e)
    }
  }
  // 登录/注册/找回密码等失败不是会话失效;只有刷新令牌被拒才清登录态
  if (isSession && !/(^|\/)auth\/refresh(?:[/?#]|$)/.test(url)) return Promise.reject(rejection)
  if (isHostedPage) return Promise.reject(rejection)
  userStore.logout()
  if (config?.method !== 'get') redirectToLogin()
  return Promise.reject(rejection)
}

request.interceptors.response.use(
  (response) => {
    netFailGate.ok()
    const res = response.data
    if (res.code !== undefined && res.code !== 0) {
      // 业务层 401(后端 BizException 走 HTTP 200 + code=401):先按未认证走续期重放
      if (res.code === 401) return handleUnauthorized(response.config, res)
      // 5xx 级系统异常附上 tid,用户报障时可直接拿它到运维"详细日志"页检索
      const tid = response.headers?.['x-trace-id']
      if (!response.config?.isBackgroundRead?.()) {
        ElMessage.error((res.code >= 500 && tid ? `[tid:${tid}] ` : '') + (res.message || i18n.global.t('common.requestFailed')))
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
    if (status === 401 && error.config) return handleUnauthorized(error.config, error)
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
