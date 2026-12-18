// 只在原生壳的首屏绘制后加载。网页/PWA 走自己的刷新机制，APK/IPA 也有独立的检查入口。
import { reactive } from 'vue'
import { CapacitorHttp } from '@capacitor/core'
import { App } from '@capacitor/app'
import { compareVersion } from '@/utils/appUpdate'
import { getWebVersion, isIOSApp } from '@/utils/platform'
import { getAppVersion } from './version'
import { getWebInfo, notifyWebReady, stageWeb } from './updater'

const AUTO = 'ihomy:web:autoUpdate'
const LAST = 'ihomy:web:lastUpdateCheck'
const HOUR = 60 * 60 * 1000
const MANIFEST = 'https://ihomy.top/files/app/web/latest.json'
const VERSION = /^V\d{1,4}\.\d{1,4}$/
let inFlight = null
let listening = false

function autoEnabled() {
  try {
    return localStorage.getItem(AUTO) !== '0'
  } catch {
    return false
  }
}

export const webUpdateState = reactive({
  supported: false,
  auto: autoEnabled(),
  checking: false,
  downloading: false,
  pendingVersion: '',
  failedVersion: '',
})

function refresh(info) {
  webUpdateState.supported = info?.signedUpdates === true
  webUpdateState.pendingVersion = VERSION.test(info?.pendingVersion) ? info.pendingVersion : ''
  webUpdateState.failedVersion = VERSION.test(info?.failedVersion) ? info.failedVersion : ''
}

export function setWebAutoUpdate(enabled) {
  localStorage.setItem(AUTO, enabled ? '1' : '0')
  webUpdateState.auto = enabled
}

async function fetchManifest() {
  // 共享资源是公开静态文件。原生请求不依赖静态站点的 CORS，也不经过附加登录令牌的 API 拦截器。
  const res = await CapacitorHttp.get({
    url: MANIFEST + '?t=' + Date.now(),
    headers: { Accept: 'application/json', Cookie: '', 'Cache-Control': 'no-cache' },
    connectTimeout: 10000,
    readTimeout: 10000,
    disableRedirects: true,
    responseType: 'text',
  })
  if (res.status === 404) return null
  if (res.status !== 200) throw new Error('manifest-unavailable')
  const data = typeof res.data === 'string' ? JSON.parse(res.data) : res.data
  const { version, sha256, size, minShell, minIOS, signature } = data
  if (
    ![version, minShell, minIOS].every((v) => typeof v === 'string' && VERSION.test(v)) ||
    typeof sha256 !== 'string' ||
    !/^[a-f0-9]{64}$/.test(sha256) ||
    !Number.isSafeInteger(size) ||
    size <= 0 ||
    typeof signature !== 'string' ||
    !signature
  ) {
    throw new Error('invalid-manifest')
  }
  return { version, sha256, size, minShell, minIOS, signature }
}

async function stage(request) {
  const [info, rawShell] = await Promise.all([getWebInfo(), getAppVersion()])
  if (!info?.signedUpdates) return 'unavailable'
  refresh(info)
  const manifest = await fetchManifest()
  const pending = webUpdateState.pendingVersion
  const noUpdate = pending ? 'pending' : 'latest'
  if (!manifest) return noUpdate
  const { version, minShell, minIOS } = manifest
  const shell = /^V/i.test(rawShell) ? rawShell : 'V' + rawShell
  const page = getWebVersion()
  if (!VERSION.test(shell) || !VERSION.test(page)) return 'unavailable'
  if (compareVersion(version, page) !== 1 || (pending && compareVersion(version, pending) !== 1)) return noUpdate
  if (webUpdateState.failedVersion === version) return 'rolledBack'
  if (compareVersion(shell, isIOSApp() ? minIOS : minShell) === -1) return 'requiresShell'
  if (!request.interactive && !webUpdateState.auto) return 'disabled'

  webUpdateState.downloading = true
  const result = await stageWeb(manifest)
  if (result?.pendingVersion !== version) return 'unavailable'
  webUpdateState.pendingVersion = version
  return 'pending'
}

// 手动检查可跳过开关和节流。同一时间只跑一次检查，自动检查失败不会打断使用。
export function checkWebUpdate(interactive = false) {
  if (inFlight) {
    if (interactive) inFlight.interactive = true
    return inFlight.promise
  }
  if (!webUpdateState.supported || navigator.onLine === false) return 'unavailable'
  try {
    const now = Date.now()
    const age = now - Number(localStorage.getItem(LAST))
    if (!interactive && (!webUpdateState.auto || (age >= 0 && age < HOUR))) return 'disabled'
    localStorage.setItem(LAST, String(now))
  } catch {
    if (!interactive) return 'disabled'
  }
  webUpdateState.checking = true
  inFlight = { interactive }
  inFlight.promise = stage(inFlight)
    .catch(() => 'unavailable')
    .finally(() => {
      webUpdateState.checking = false
      webUpdateState.downloading = false
      inFlight = null
    })
  return inFlight.promise
}

export async function webPainted() {
  // 必须独立于更新检查，先向原生提交真实页面版本。失败时由原生决定回滚。
  const ready = await notifyWebReady(getWebVersion())
  if (!ready?.ok) return
  refresh(await getWebInfo())
  if (!webUpdateState.supported) return
  if (!listening) {
    listening = true
    App.addListener('appStateChange', ({ isActive }) => {
      if (isActive) checkWebUpdate()
    }).catch(() => {})
  }
  return checkWebUpdate()
}
