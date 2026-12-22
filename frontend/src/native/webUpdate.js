// 只在原生壳的首屏绘制后加载。网页/PWA 走自己的刷新机制，APK/IPA 也有独立的检查入口。
import { reactive } from 'vue'
import { CapacitorHttp } from '@capacitor/core'
import { App } from '@capacitor/app'
import { compareVersion } from '@/utils/appUpdate'
import { getWebVersion, isIOSApp } from '@/utils/platform'
import { getAppVersion } from './version'
import { getWebInfo, notifyWebReady, stageWeb } from './updater'
import { onWifi } from './wifi'

const AUTO = 'ihomy:web:autoUpdate'
const NEXT = 'ihomy:web:nextUpdateCheck'
const RETRY = 60 * 1000
const HOUR = 60 * 60 * 1000
const MANIFEST = 'https://ihomy.top/files/app/web/latest.json'
const VERSION = /^V\d{1,4}\.\d{1,4}$/
// 两端原生层已明确拒绝的包，按正常间隔检查新版，避免反复下载同一份坏包。
const REJECTED = new Map([
  ...['invalid-manifest', 'incompatible-shell', 'bad-version', 'version-blocked'].map((code) => [code, 'manifest']),
  ...['invalid-signature', 'bad-signature', 'bad-key', 'bad-sha', 'checksum-mismatch', 'size-mismatch'].map((code) => [
    code,
    'verification',
  ]),
  ...['extract-failed', 'bundle-too-large', 'too-many-entries', 'bad-entry', 'zip-slip', 'missing-index'].map((code) => [code, 'archive']),
])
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
  issue: '',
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
  const { version, sha256, size, minShell, minIOS, signature } = data ?? {}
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

function issueFor(error) {
  return (
    (error instanceof SyntaxError ? 'manifest' : REJECTED.get(error?.code) || REJECTED.get(error?.message ?? error)) ||
    (webUpdateState.downloading ? 'download' : 'check')
  )
}

// 只查清单和版本，不下载：手动检查时先看有没有新内容，再由用户点「下载更新」。
async function inspect() {
  const [info, rawShell] = await Promise.all([getWebInfo(), getAppVersion()])
  if (!info?.signedUpdates) return { status: 'unavailable', manifest: null }
  refresh(info)
  const manifest = await fetchManifest()
  const pending = webUpdateState.pendingVersion
  const noUpdate = pending ? 'pending' : 'latest'
  if (!manifest) return { status: noUpdate, manifest: null }
  const { version, minShell, minIOS } = manifest
  const shell = /^V/i.test(rawShell) ? rawShell : 'V' + rawShell
  const page = getWebVersion()
  if (!VERSION.test(shell) || !VERSION.test(page)) return { status: 'unavailable', manifest: null }
  if (compareVersion(version, page) !== 1 || (pending && compareVersion(version, pending) !== 1)) {
    return { status: noUpdate, manifest }
  }
  if (webUpdateState.failedVersion === version) return { status: 'rolledBack', manifest }
  if (compareVersion(shell, isIOSApp() ? minIOS : minShell) === -1) return { status: 'requiresShell', manifest }
  return { status: 'available', manifest }
}

/** 检查页面热更新是否有新内容，不下载。 */
export async function peekWebUpdate() {
  webUpdateState.issue = ''
  try {
    return await inspect()
  } catch (error) {
    // 仅暴露已知失败阶段，避免把系统异常、网址或签名传到界面。
    webUpdateState.issue = issueFor(error)
    return { status: 'unavailable', manifest: null, issue: webUpdateState.issue }
  }
}

/** 下载并暂存一份已确认的签名页面包（手动下载与 Wi-Fi 自动更新共用）。 */
export async function stageWebRelease(manifest) {
  if (!manifest || typeof manifest !== 'object' || !manifest.version) throw new Error('invalid-manifest')
  webUpdateState.downloading = true
  webUpdateState.issue = ''
  try {
    const result = await stageWeb(manifest)
    if (result?.pendingVersion !== manifest.version) throw new Error('stage-failed')
    webUpdateState.pendingVersion = manifest.version
    return manifest.version
  } catch (error) {
    webUpdateState.issue = issueFor(error)
    throw error
  } finally {
    webUpdateState.downloading = false
  }
}

async function stage(request) {
  const probe = await inspect()
  if (probe.status !== 'available') return probe.status
  if (!request.interactive && (!webUpdateState.auto || !(await onWifi()))) return 'disabled'
  const pendingVersion = await stageWebRelease(probe.manifest)
  return pendingVersion ? 'pending' : 'unavailable'
}

async function runCheck(request) {
  let delay = HOUR
  try {
    const result = await stage(request)
    if (result === 'unavailable' || result === 'disabled') delay = RETRY
    return result
  } catch (error) {
    // 仅暴露已知失败阶段，避免把系统异常、网址或签名传到界面。
    const reason = error instanceof SyntaxError ? 'manifest' : REJECTED.get(error?.code) || REJECTED.get(error?.message ?? error)
    webUpdateState.issue = reason || webUpdateState.issue || (webUpdateState.downloading ? 'download' : 'check')
    if (!reason) delay = RETRY
    return 'unavailable'
  } finally {
    try {
      localStorage.setItem(NEXT, String(Date.now() + delay))
    } catch {
      // 保存检查时间失败不影响已暂存的页面。
    }
  }
}

// 手动检查可跳过开关和节流。同一时间只跑一次检查，自动检查失败不会打断使用。
export function checkWebUpdate(interactive = false) {
  if (inFlight) {
    if (interactive) inFlight.interactive = true
    return inFlight.promise
  }
  webUpdateState.issue = ''
  if (!webUpdateState.supported || navigator.onLine === false) return 'unavailable'
  try {
    const now = Date.now()
    const remaining = Number(localStorage.getItem(NEXT)) - now
    if (!interactive && (!webUpdateState.auto || (remaining > 0 && remaining <= HOUR))) return 'disabled'
    // 冷启动过程中可能被系统结束进程。完成前只限流一分钟，下次回前台再试。
    localStorage.setItem(NEXT, String(now + RETRY))
  } catch {
    if (!interactive) return 'disabled'
  }
  webUpdateState.checking = true
  inFlight = { interactive }
  inFlight.promise = runCheck(inFlight).finally(() => {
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
