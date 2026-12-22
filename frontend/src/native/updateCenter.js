// 应用更新中心:把「检查 → 优先热更新、必要时安装包」的判定收在一处。
// 设置页的检查/下载按钮与 Wi-Fi 自动更新都走这里;网页热更新状态在 webUpdate.js,
// 安装包下载/安装弹窗在 appUpdate.js,两者不各查各的。
import { reactive } from 'vue'
import request from '@/api/request'
import { serverUrl } from '@/utils/assetUrl'
import { apkFileName, chooseUpdate, compareVersion, parseVersion, updatePlan, webFileName } from '@/utils/appUpdate'
import { getWebVersion, isAndroidApp, isIOSApp } from '@/utils/platform'
import { getAppVersion } from './version'
import { autoInstallApk, getAutoUpdate, getWebInfo, queryApkDownload, startApkDownload } from './updater'
import { peekWebUpdate, stageWebRelease, webUpdateState } from './webUpdate'
import { onWifi } from './wifi'
import { presentAppUpdate } from './appUpdate'
import { findIosUpdate, iosAutoCheckEnabled, openIosUpdate } from './iosUpdate'

/** 安装包下限:真包 50MB 上下,低于这个数说明拿到的是错误页/半截文件 */
const MIN_APK_BYTES = 1024 * 1024
const AUTO_NEXT = 'ihomy:update:nextAutoCheck'
const AUTO_INTERVAL = 60 * 60 * 1000

export const updateCenterState = reactive({
  checking: false,
  downloading: false,
  /** 最近一次检查到的更新目标:{ kind, version, ... } */
  target: null,
  /** idle | available | downloaded | latest | error */
  phase: 'idle',
  issue: '',
})

async function fetchLatest() {
  const res = await request.get('/public/app/latest')
  if (!res || typeof res !== 'object') throw new Error('latest-unavailable')
  return res
}

async function apkTarget(data, required) {
  const file = apkFileName(data.version)
  if (!file || !data.url) throw new Error('latest-invalid')
  const pending = await queryApkDownload()
  const sameFile = !!(pending && pending.file === file)
  const downloaded = sameFile && pending.status === 'SUCCESSFUL' && Number(pending.size) >= MIN_APK_BYTES
  const running = sameFile && ['PENDING', 'RUNNING', 'PAUSED'].includes(pending.status)
  return {
    kind: 'apk',
    version: data.version,
    notes: data.notes || '',
    required: !!required,
    url: data.url,
    file,
    downloaded,
    running,
    data,
  }
}

/**
 * 判定这次应该更新什么:强制更新 → 安装包;否则兼容的签名热更新 → 热更新;
 * 热更新不满足(老壳/壳版本不够/页面包启动失败)且有新版安装包 → 安装包;否则最新。
 */
export async function resolveUpdateTarget() {
  if (isIOSApp()) {
    const update = await findIosUpdate()
    return update ? { kind: 'ios', version: update.version, url: update.url, notes: '' } : { kind: 'none' }
  }
  if (!isAndroidApp()) return { kind: 'none' }
  const data = await fetchLatest()
  const rawShell = await getAppVersion()
  const shellVersion = /^V/i.test(rawShell || '') ? rawShell : `V${rawShell || ''}`
  const rawPage = getWebVersion() || shellVersion
  const pageVersion = /^V/i.test(rawPage) ? rawPage : `V${rawPage}`
  const info = await getWebInfo()
  const signed = !!info?.signedUpdates
  const apkPlan = updatePlan({ current: shellVersion, latest: data.version, minSupported: data.minSupported })
  if (apkPlan.kind === 'unknown') throw new Error('unknown-version')
  if (apkPlan.kind === 'required') return apkTarget(data, true)

  if (signed) {
    if (parseVersion(info.pendingVersion) && compareVersion(info.pendingVersion, pageVersion) > 0) {
      return { kind: 'pending', version: info.pendingVersion, notes: '' }
    }
    const probe = await peekWebUpdate()
    if (probe.status === 'pending') {
      const version = webUpdateState.pendingVersion || info.pendingVersion || ''
      if (parseVersion(version) && compareVersion(version, pageVersion) > 0) {
        return { kind: 'pending', version, notes: '' }
      }
      return { kind: 'none' }
    }
    if (probe.status === 'available' && probe.manifest) {
      return {
        kind: 'web',
        version: probe.manifest.version,
        notes: probe.manifest.notes || '',
        manifest: probe.manifest,
      }
    }
    // requiresShell / rolledBack / 清单暂不可用:热更不能满足时改走安装包
    return apkPlan.kind === 'optional' ? apkTarget(data, false) : { kind: 'none' }
  }

  const currentPage = info && info.hot && info.version ? info.version : shellVersion
  const plan = chooseUpdate({
    shellVersion,
    pageVersion: currentPage,
    apkLatest: data.version,
    minSupported: data.minSupported,
    web: info ? data.web : null,
    webSupported: !!info,
  })
  if (plan.kind === 'web') {
    const web = data.web || {}
    if (web.version && web.url && web.sha256 && webFileName(web.version)) {
      return { kind: 'legacy-web', version: web.version, notes: web.notes || '', data, required: false }
    }
    return apkPlan.kind === 'optional' ? apkTarget(data, false) : { kind: 'none' }
  }
  if (plan.kind === 'apk') return apkTarget(data, plan.required)
  return { kind: 'none' }
}

/** 设置页「检查更新」:只判断有没有新内容,不自动下载。 */
export async function checkForUpdate() {
  if (updateCenterState.checking || updateCenterState.downloading) return null
  updateCenterState.checking = true
  updateCenterState.issue = ''
  try {
    const target = await resolveUpdateTarget()
    updateCenterState.target = target
    updateCenterState.phase = target.kind === 'none' ? 'latest' : target.kind === 'pending' ? 'downloaded' : 'available'
    return target
  } catch (error) {
    console.warn('[updateCenter] 检查更新失败', error)
    updateCenterState.target = null
    updateCenterState.phase = 'error'
    updateCenterState.issue = 'check'
    return null
  } finally {
    updateCenterState.checking = false
  }
}

/** 设置页「下载更新」:按检查结果优先暂存热更新,必要时打开安装包下载。 */
export async function downloadUpdate() {
  const target = updateCenterState.target
  if (!target || target.kind === 'none' || target.kind === 'pending' || updateCenterState.downloading) return false

  if (target.kind === 'ios') {
    const opened = await openIosUpdate({ version: target.version, url: target.url })
    if (!opened) return false
    updateCenterState.target = null
    updateCenterState.phase = 'idle'
    return true
  }

  if (target.kind === 'web') {
    updateCenterState.downloading = true
    updateCenterState.issue = ''
    try {
      await stageWebRelease(target.manifest)
      updateCenterState.target = { kind: 'pending', version: target.version, notes: target.notes || '' }
      updateCenterState.phase = 'downloaded'
      return true
    } catch (error) {
      console.warn('[updateCenter] 下载页面更新失败', error)
      updateCenterState.phase = 'error'
      updateCenterState.issue = webUpdateState.issue || 'download'
      return false
    } finally {
      updateCenterState.downloading = false
    }
  }

  if (target.kind === 'apk' || target.kind === 'legacy-web') {
    const plan =
      target.kind === 'legacy-web'
        ? { kind: 'web', required: false, version: target.version }
        : { kind: 'apk', required: !!target.required, version: target.version }
    const ok = await presentAppUpdate(target.data, plan, { interactive: true, autoStart: true })
    if (!ok) {
      updateCenterState.phase = 'error'
      updateCenterState.issue = 'download'
      return false
    }
    // 安装包/旧热更由 AppUpdateDialog 接管进度,设置页按钮回到「检查更新」
    updateCenterState.target = null
    updateCenterState.phase = 'idle'
    return true
  }
  return false
}

function autoDue() {
  try {
    const next = Number(localStorage.getItem(AUTO_NEXT)) || 0
    return !next || Date.now() >= next
  } catch {
    return true
  }
}

function markAutoChecked() {
  try {
    localStorage.setItem(AUTO_NEXT, String(Date.now() + AUTO_INTERVAL))
  } catch {
    // 存不上只影响节流,不影响更新
  }
}

async function autoDownloadApk(target) {
  if (target.required) {
    // 强制更新必须让用户看到,不能静默跳过
    await presentAppUpdate(target.data, { kind: 'apk', required: true, version: target.version }, { interactive: false, autoStart: false })
    return 'required'
  }
  if (target.downloaded) {
    try {
      await autoInstallApk(target.file)
      return 'ready'
    } catch (error) {
      console.warn('[updateCenter] 自动安装已下载的安装包失败', error)
      return 'error'
    }
  }
  if (target.running) return 'downloading'
  try {
    await startApkDownload({ url: serverUrl(target.url), file: target.file, silent: true })
    return 'downloading'
  } catch (error) {
    console.warn('[updateCenter] 后台下载安装包失败', error)
    return 'error'
  }
}

/**
 * Wi-Fi 下的后台自动检查与静默下载:
 * 热更新直接暂存;安装包交给系统下载器静默下载,不弹下载窗口。
 */
export async function autoCheckUpdate({ force = false } = {}) {
  if (!isAndroidApp()) return 'skip'
  if (!force && !autoDue()) return 'throttled'
  if (!(await getAutoUpdate()).enabled) return 'disabled'
  if (!(await onWifi())) return 'no-wifi'
  markAutoChecked()
  if (webUpdateState.checking || webUpdateState.downloading || updateCenterState.downloading) return 'busy'

  let target
  try {
    target = await resolveUpdateTarget()
  } catch (error) {
    console.warn('[updateCenter] 自动检查更新失败', error)
    return 'error'
  }
  if (target.kind === 'none' || target.kind === 'pending') return target.kind

  if (target.kind === 'web') {
    updateCenterState.downloading = true
    try {
      await stageWebRelease(target.manifest)
      if (updateCenterState.phase === 'available' && updateCenterState.target?.kind === 'web') {
        updateCenterState.target = { kind: 'pending', version: target.version, notes: target.notes || '' }
        updateCenterState.phase = 'downloaded'
      }
      return 'staged'
    } catch (error) {
      return 'error'
    } finally {
      updateCenterState.downloading = false
    }
  }
  if (target.kind === 'legacy-web') {
    await presentAppUpdate(target.data, { kind: 'web', required: false, version: target.version }, { interactive: false, autoStart: true })
    return 'legacy'
  }
  if (target.kind === 'apk') return autoDownloadApk(target)
  return 'none'
}

let hooked = false

function hookForeground() {
  if (hooked) return
  hooked = true
  import('@capacitor/app')
    .then(({ App }) => {
      App.addListener('appStateChange', ({ isActive }) => {
        if (!isActive) return
        // 给 webPainted 的回前台检查让路,避免两边同时拉清单
        setTimeout(() => {
          autoCheckUpdate()
        }, 1500)
      }).catch(() => {})
    })
    .catch(() => {})
}

/** 首屏确认完毕后的启动入口:安装后台自动检查(仅 Android;iOS 由 iosUpdate 自己节流)。 */
export async function onAppReady() {
  hookForeground()
  if (isIOSApp()) {
    if (!iosAutoCheckEnabled()) return
    if (!(await onWifi())) return
    if (typeof document !== 'undefined' && document.hidden) return
    try {
      const { checkIosUpdate } = await import('./iosUpdate')
      return checkIosUpdate()
    } catch {
      return
    }
  }
  return autoCheckUpdate({ force: true })
}
