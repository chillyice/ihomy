// 应用入口:装配 Pinia(状态)与 Router(路由),引入全局样式与国际化
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import i18n, { ensureLocale, selectLocale } from './i18n'
import 'element-plus/theme-chalk/dark/css-vars.css'
import './styles/main.css'
// 命令式 API(ElMessage/ElMessageBox/ElNotification/ElLoading)不经过模板按需加载,
// 样式必须显式引入,否则弹窗/吐司以无样式裸 DOM 渲染到文档流末尾(不可见)
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import 'element-plus/es/components/notification/style/css'
import 'element-plus/es/components/loading/style/css'
import { isDemoSite, admitWorkspace, blockedMessage } from './workspace/site'
import { initTheme } from './theme'
import { a11yClick } from './utils/a11y'
import { isNativeApp } from './utils/platform'
import { allowHostedRoute, hostSession, isHostedPage } from './native/hostSession'
import { applyBootTokens, setBootTokens, useUserStore } from './stores/user'
import { useAppIconStore } from './stores/appIcon'
import { initialRouteStatus, retireHostedWorker, watchServiceWorkerUpdates } from './utils/chunkHeal'

// 天气图标字体仅在天气面板/光照测试台用,异步加载不阻塞首屏
import('qweather-icons/font/qweather-icons.css')

initTheme()

// 原生壳标识:安卓/iOS 有系统手势区/状态栏,网页端没有——
// 安全区兜底规则(如游戏沉浸态顶缘手势区避让)按这个类精准限定,不误伤浏览器/PWA
if (isNativeApp()) document.documentElement.classList.add('app-native')

// 壳内令牌在 Keystore,读取是异步的:必须在挂载前完成,否则首帧会以游客态渲染
// (首页会先拉一批游客数据、再突变登录态)。Web 端直接跳过。
async function loadBootTokens() {
  const { readTokens } = await import('./native/secureStore')
  const tokens = await readTokens()
  if (!tokens) return
  setBootTokens(tokens)
  // 超过等待时限才读到的令牌:补进已创建的 store,避免这次启动一直停在未登录态
  if (applyBootTokens(tokens)) {
    const current = router.currentRoute.value
    if (current.name === 'Login') router.replace(current.query.redirect || '/')
  }
}

async function preloadNativeSession() {
  if (!isNativeApp()) return
  try {
    // 原生桥异常绝不能让启动卡住:最多等 3s,读不到就按未登录启动(晚到仍会回填)
    const timeout = new Promise((resolve) => setTimeout(resolve, 3000))
    await Promise.race([loadBootTokens(), timeout])
  } catch (e) {
    console.warn('[native] 启动读取登录态失败', e)
  }
}

async function boot() {
  if (isDemoSite || location.hash === '#ihomy-demo') {
    if (!isDemoSite || !(await admitWorkspace(isHostedPage, isNativeApp()))) {
      const root = document.getElementById('app')
      root.setAttribute('role', 'alert')
      root.textContent = blockedMessage(navigator.language)
      return
    }
    if (location.hash === '#ihomy-demo') history.replaceState(null, '', location.pathname)
  }
  // 旧版 WebView 也装过站点的离线壳。只在首次挂载前切换到网络入口，避免刷新正在编辑的页面。
  if (isHostedPage && (await retireHostedWorker(navigator.serviceWorker, location.origin))) {
    window.location.reload()
    return
  }
  if (
    import.meta.env.PROD &&
    import.meta.env.MODE !== 'app' &&
    !isDemoSite &&
    !isHostedPage &&
    window === window.top &&
    'serviceWorker' in navigator
  ) {
    const install = () => navigator.serviceWorker.register('/sw.js', { scope: '/' }).catch(() => {})
    if (document.readyState === 'complete') install()
    else window.addEventListener('load', install, { once: true })
  }
  // 预读失败也必须继续启动(否则整页空白,比游客态更糟)
  if (!isHostedPage) await preloadNativeSession()
  const app = createApp(App, { initialRoute: initialRouteStatus(router) })
  app.use(createPinia())
  if (isHostedPage) {
    // 老版容器注入的资料不能带进新账号。凭证只保留在内存中。
    for (const key of ['token', 'refreshToken', 'userInfo']) localStorage.removeItem(key)
    const snapshot = await hostSession('open').catch(() => null)
    if (!snapshot) {
      const retry = document.createElement('button')
      retry.textContent = i18n.global.t('common.retry')
      retry.onclick = () => window.location.reload()
      document.getElementById('app')?.replaceChildren(retry)
      return
    }
    // 账号、家庭和强制改密由宿主维护，不在 WebView 再创建另一份身份。
    router.beforeEach(allowHostedRoute)
    useUserStore().$patch({ token: snapshot.accessToken, userInfo: snapshot.user })
    if (!isDemoSite && location.pathname === '/chat' && window.webkit?.messageHandlers?.ihomyHost) {
      import('./native/callDisplay').then(({ installHostedCallDisplay }) => installHostedCallDisplay(window)).catch(() => {})
    }
    if (snapshot.appearance) {
      const { useThemeStore } = await import('./stores/theme')
      // 语言和晨暮都以当前原生设置为准，不能把它们写入另一个浏览器会话。
      const applyAppearance = ({ locale, ...appearance }) => {
        useThemeStore().setPreference(appearance, { sweep: false, persist: false })
        selectLocale(locale)
      }
      applyAppearance(snapshot.appearance)
      window.addEventListener('ihomy-appearance', ({ detail }) => {
        if (!detail) return
        if (detail.locale === 'en') ensureLocale('en').catch(() => {})
        applyAppearance(detail)
      })
    }
  }
  useAppIconStore().initialize()
  // 在权限守卫之后、游戏模块求值之前准备本机文件，直达链接和房间跳转走同一条路径。
  if (import.meta.env.MODE === 'app') {
    router.beforeEach(async (to, from) => {
      if (to.path.startsWith('/games/')) {
        const { prepareGame } = await import('./native/gameDownload')
        return prepareGame(to, from)
      }
    })
  }
  app.use(router)
  app.use(i18n)
  app.directive('a11y-click', a11yClick)

  // 英文文案是懒加载 chunk:首屏语言为英文时先补齐再挂载,避免闪一下中文/键名
  // (同样加超时兜底:chunk 取不下来也要能挂载,回落中文文案)
  const mount = () => {
    app.mount('#app')
    // 页面重载后仅为有跟做计时的设备恢复提醒。
    try {
      if (localStorage.getItem('ihomy:kitchen:dishes')) {
        import('./views/kitchen/dishTasks').then(({ installDishes }) => installDishes()).catch(() => {})
      }
    } catch {
      /* 隐私模式 */
    }
    // 常开页面(壁纸大屏/桌面壁纸)不会自己发现部署:SW 就绪后、回到前台、每半小时各要一次新清单,
    // 否则预缓存里的旧 index.html 会一直指向已删除的 chunk(自愈见 utils/chunkHeal.js)
    if (!isDemoSite && !isHostedPage && window === window.top) watchServiceWorkerUpdates({ sw: navigator.serviceWorker, doc: document })
  }
  if (i18n.global.locale.value === 'en') {
    const timeout = new Promise((resolve) => setTimeout(resolve, 1500))
    Promise.race([ensureLocale('en').catch(() => {}), timeout]).then(mount)
  } else {
    mount()
  }
}

boot()
