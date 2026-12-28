// 用户状态 store:统一处理登录、续期、切换家庭与登出。
// 令牌存储:Web 用 localStorage;Capacitor 壳内用 Keystore(见 native/secureStore.js),
// localStorage 只保留非敏感的 userInfo。
import { defineStore } from 'pinia'
import request from '@/api/request'
import { hostSession, isHostedPage } from '@/native/hostSession'
import { isNativeApp } from '@/utils/platform'
import { writeTokens, clearTokens } from '@/native/secureStore'

// 壳内 Keystore 是异步的:main.js 在挂载前把令牌预读到这里,store 首次初始化即可拿到,
// 避免首帧以游客态渲染(否则会先拉一批游客数据再突变登录态)
let bootTokens = null
// 用户已显式改过登录态(登录/登出)后,晚到的启动预读结果不得再回填覆盖
let tokensTouched = false
export function setBootTokens(tokens) {
  if (tokens?.token) bootTokens = tokens
}
// 启动预读超过等待时限才返回时,把令牌补进已经创建的 store;
// 若期间已发生登录/登出或 store 已有令牌则忽略,防止旧令牌复活
export function applyBootTokens(tokens) {
  if (!tokens?.token || tokensTouched) return false
  try {
    const store = useUserStore()
    if (store.token || store.refreshToken) return false
    store.token = tokens.token
    store.refreshToken = tokens.refreshToken || ''
    bootTokens = tokens
    return true
  } catch {
    return false
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    // 初始化时恢复登录态:壳内取启动预读值,Web 取 localStorage
    token: (bootTokens ? bootTokens.token : localStorage.getItem('token')) || '',
    refreshToken: (bootTokens ? bootTokens.refreshToken : localStorage.getItem('refreshToken')) || '',
    userInfo: JSON.parse(localStorage.getItem('userInfo') || 'null'),
    bgMusicVersion: 0,
  }),
  getters: {
    isLoggedIn: (state) => !!state.token,
    // 当前家庭角色是否为家长(OWNER 权限豁免的依据)
    isOwner: (state) => state.userInfo?.role === 'OWNER',
    // 记账本档位(登录/续期时由后端下发 NONE/READ/WRITE/MANAGE):
    // 老缓存没有该字段时按角色兜底——家长可管理、其他成员可记账(与后端默认口径一致)
    bookLevel: (state) => {
      if (!state.token) return 'NONE'
      return state.userInfo?.bookLevel || (state.userInfo?.role === 'OWNER' ? 'MANAGE' : 'WRITE')
    },
    // 能否查看账本/总账/理财与首页收支卡、资产卡
    canReadBook() {
      return ['READ', 'WRITE', 'MANAGE'].includes(this.bookLevel)
    },
    // 能否记账(记一笔/导入/周期生成);改删他人另看 canManageBook
    canWriteBook() {
      return ['WRITE', 'MANAGE'].includes(this.bookLevel)
    },
    // 能否改删他人账目与账户/预算/周期/理财配置
    canManageBook() {
      return this.bookLevel === 'MANAGE'
    },
    // 是否为运维管理员(V3.8:仅能访问 /ops 运维页;与家庭角色正交,可同时是某家庭 OWNER + 系统级 OPS)
    isOps: (state) => !!state.userInfo?.isOps,
    // 是否为纯 OPS 账号(只有 OPS 角色,没有家庭角色,不显示侧边栏)
    isPureOps: (state) => state.userInfo?.role === 'OPS',
    // 检查用户是否拥有某权限码(基于登录时返回的 permissions 列表)
    hasPerm: (state) => (code) => {
      const perms = state.userInfo?.permissions
      if (!perms || !Array.isArray(perms)) return false
      return perms.includes(code)
    },
    isGuest: (state) => !state.token,
    // 首登强制改密(种子账号 admin/ops):为 true 时必须先改密才能使用其它功能
    mustChangePassword: (state) => !!state.userInfo?.mustChangePassword,
  },
  actions: {
    async login(payload) {
      if (isHostedPage) throw new Error('Session is managed by the host')
      // 登录成功后保存 token 与用户信息,并同步 localStorage
      const data = await request.post('/auth/login', payload)
      await this.setToken(data.accessToken, data.refreshToken)
      this.userInfo = data.user
      localStorage.setItem('userInfo', JSON.stringify(data.user))
      return data
    },
    // 检查 userInfo 是否完整(含 permissions 字段),不完整则静默刷新一次
    async ensureUserInfo() {
      // userInfo 缺失(如重装后只剩 Keystore 令牌)也要补一次,否则权限判断全空
      if (this.token && (!this.userInfo || this.userInfo.permissions === undefined)) {
        try {
          await this.refresh()
        } catch (e) {
          /* 忽略,下次 401 会处理 */
        }
      }
    },
    async register(payload) {
      // 注册仅返回结果,不保存 token:注册成功后由页面跳转登录页
      return await request.post('/auth/register', payload)
    },
    async refresh() {
      if (isHostedPage) {
        const sentToken = this.token
        const { accessToken, user } = await hostSession('refresh', sentToken)
        if (this.token !== sentToken || this.userInfo?.id !== user.id || this.userInfo?.familyId !== user.familyId) {
          throw new Error('Host session changed')
        }
        this.$patch({ token: accessToken, userInfo: user })
        return
      }
      if (!this.refreshToken) throw new Error('no refresh token')
      // 用 refresh token 换取新 access token(由请求拦截器 401 流程调用)
      const data = await request.post('/auth/refresh', { refreshToken: this.refreshToken })
      // 轮换后的 refresh token 必须落盘完成再返回:进程随后被挂起/杀死时,
      // 旧令牌已被服务端拉黑,丢了新令牌下次启动就会被登出
      await this.setToken(data.accessToken, data.refreshToken)
      this.userInfo = data.user
      localStorage.setItem('userInfo', JSON.stringify(data.user))
    },
    async switchFamily(familyId, setDefault = false) {
      if (isHostedPage) throw new Error('Session is managed by the host')
      // 切换当前家庭:后端按新家庭重签 token,前端整体替换本地凭证
      const data = await request.post('/auth/family/switch', { familyId, setDefault })
      if (typeof navigator !== 'undefined') navigator.serviceWorker?.controller?.postMessage({ channel: 'ihomy-meal', kind: 'clear' })
      await this.setToken(data.accessToken, data.refreshToken)
      this.userInfo = data.user
      localStorage.setItem('userInfo', JSON.stringify(data.user))
      return data
    },
    async changePassword(payload) {
      if (isHostedPage) throw new Error('Session is managed by the host')
      // 修改密码:后端重签令牌并清除强制改密标记,整体替换本地凭证
      const data = await request.put('/profile/password', payload)
      await this.setToken(data.accessToken, data.refreshToken)
      this.userInfo = data.user
      localStorage.setItem('userInfo', JSON.stringify(data.user))
      return data
    },
    // 同步账本档位(账本页每次进入都向 /book/permission 取一次最新值,家长改档后无需重新登录)
    setBookLevel(level) {
      if (!this.userInfo || !level) return
      this.userInfo = { ...this.userInfo, bookLevel: level }
      if (!isHostedPage) localStorage.setItem('userInfo', JSON.stringify(this.userInfo))
    },
    // 同步本人在线状态偏好(个人设置切换后立即生效,刷新/换设备由登录响应恢复)
    setPresence(status) {
      if (!this.userInfo || !status) return
      this.userInfo = { ...this.userInfo, presenceStatus: status }
      if (!isHostedPage) localStorage.setItem('userInfo', JSON.stringify(this.userInfo))
    },
    setToken(token, refreshToken) {
      if (isHostedPage) throw new Error('Session is managed by the host')
      tokensTouched = true
      this.token = token
      // 首登强制改密时后端不签发刷新令牌(refreshToken 为 null),归一为空串避免存成 "null"
      this.refreshToken = refreshToken || ''
      if (isNativeApp()) {
        // 侧载包无商店保护:令牌只进 Keystore,localStorage 不落敏感值;
        // 返回落盘 Promise,续期等关键路径会 await 它确保轮换结果已持久化
        return writeTokens(this.token, this.refreshToken).catch(() => {})
      }
      localStorage.setItem('token', token || '')
      localStorage.setItem('refreshToken', refreshToken || '')
      return Promise.resolve()
    },
    bumpBgMusic() {
      this.bgMusicVersion++
    },
    logout() {
      if (typeof navigator !== 'undefined') navigator.serviceWorker?.controller?.postMessage({ channel: 'ihomy-meal', kind: 'clear' })
      tokensTouched = true
      // 通知后端登出(access 与本次会话的 refresh token 一并吊销),再清空本地登录态
      if (isHostedPage) hostSession('logout', this.token).catch(() => {})
      else if (this.token || this.refreshToken) request.post('/auth/logout', { refreshToken: this.refreshToken }).catch(() => {})
      this.token = ''
      this.refreshToken = ''
      this.userInfo = null
      localStorage.removeItem('token')
      localStorage.removeItem('refreshToken')
      localStorage.removeItem('userInfo')
      // 壳内令牌在 Keystore,必须同步清掉,否则下次启动会把已登出的会话读回来
      if (isNativeApp()) clearTokens().catch(() => {})
      // 清掉 Service Worker 缓存过的接口响应,避免登出后仍可离线读到上一账号的数据
      if (typeof caches !== 'undefined') caches.delete('api-cache').catch(() => {})
    },
  },
})

// 多标签共享登录态:refresh token 每次续期即轮换(旧值作废),另一标签轮换后必须同步到本标签,
// 否则本标签仍拿旧令牌续期会被判失效、把自己(乃至整个浏览器)登出。storage 事件只在其他标签发写时触发。
if (typeof window !== 'undefined' && !isHostedPage) {
  window.addEventListener('storage', (e) => {
    if (e.key !== 'token' && e.key !== 'refreshToken' && e.key !== 'userInfo') return
    const store = useUserStore()
    store.token = localStorage.getItem('token') || ''
    store.refreshToken = localStorage.getItem('refreshToken') || ''
    try {
      store.userInfo = JSON.parse(localStorage.getItem('userInfo') || 'null')
    } catch {
      store.userInfo = null
    }
  })
}
