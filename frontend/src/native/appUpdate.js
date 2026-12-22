// App 内更新(仅原生壳):检查 → 应用内下载 → 交给系统安装器,全程不离开 ihomy。
// iOS 个人版检查同仓库的 IPA，安装交给电脑上的签名工具。新版两端的页面更新独立走 webUpdate.js。
//
// 口径:
// - 启动时静默检查一次(见 native/index.js),设置页可手动查;
// - 有新版本弹 AppUpdateDialog(组件只负责渲染,状态都在这里);
// - 低于 minSupported = 强制更新,弹窗不给「稍后」;
// - 版本号解析失败一律不提示(宁漏不误),服务端版本比本机低也不提示降级;
// - **下载交给系统 DownloadManager**:锁屏、切后台、壳进程被杀都继续下,完成后下拉栏有通知;
//   前端只按 1 秒轮询进度,回到前台继续看,不再「锁屏就失败」;
// - 已下好的包(含上次没装成的)直接给「立即安装」,不重下 54MB;
// - 本机没给「安装未知应用」授权时,引导去系统设置,回来后自动继续安装。
import { reactive } from 'vue'
import { App as CapApp } from '@capacitor/app'
import { ElMessage } from '@/utils/overlayFeedback'
import i18n from '@/i18n'
import request from '@/api/request'
import { serverUrl } from '@/utils/assetUrl'
import { isAndroidApp, isIOSApp } from '@/utils/platform'
import { apkFileName, chooseUpdate, downloadPercent, webFileName } from '@/utils/appUpdate'
import { getAppVersion } from './version'
import {
  applyWeb,
  canInstallApk,
  cleanupApks,
  cleanupWebs,
  getWebInfo,
  installApk,
  openInstallSettings,
  queryApkDownload,
  queryWebDownload,
  startApkDownload,
  startWebDownload,
} from './updater'

const t = (key, params) => i18n.global.t(key, params)

/** 安装包下限:真包 50MB 上下,低于这个数说明拿到的是错误页/半截文件,不能交给安装器 */
const MIN_APK_BYTES = 1024 * 1024
/** 进度轮询间隔:系统下载器没有推送,1 秒一次足够平滑(锁屏后轮询自动停,回前台接着查) */
const POLL_MS = 1000

/**
 * 更新弹窗状态。phase:
 * - idle        没在更新
 * - available   已发现新版本,等用户点「立即更新」(downloaded=true 时 APK 为「立即安装」)
 * - downloading 下载中(带 percent;可以锁屏/切后台)
 * - applying    Web 资源包下载完成,正在校验并应用(随后原生会重载页面)
 * - installer   已调起系统安装器(仅 APK)
 * - permission  缺「安装未知应用」授权,等用户去系统设置(仅 APK)
 * - error       下载/安装失败,可重试
 *
 * kind 区分通道:`apk` = 大更新(装安装包),`web` = 小更新(下载 Web 资源包,不重装)。
 */
export const updateState = reactive({
  visible: false,
  phase: 'idle',
  kind: 'apk',
  version: '',
  notes: '',
  required: false,
  downloaded: false,
  percent: 0,
  done: 0,
  total: 0,
  error: '',
})

/** 最近一次检查到的服务端信息 */
let info = null
/** 本次要下载的文件名(纯文件名,原生侧只认它) */
let fileName = ''
let pollTimer = null
let pollResolve = null
let pollScope = 'apk'
let downloading = false
let resumeHooked = false

async function fetchLatest() {
  try {
    const res = await request.get('/public/app/latest')
    return res && typeof res === 'object' ? res : null
  } catch (e) {
    return null
  }
}

/** 从系统设置回来后续上授权/进度:后台下载可能正好下完,回到前台立刻认领 */
function hookResume() {
  if (resumeHooked) return
  resumeHooked = true
  CapApp.addListener('appStateChange', async ({ isActive }) => {
    if (!isActive || !updateState.visible) return
    if (updateState.phase === 'permission') {
      if (await canInstallApk()) installNow()
      return
    }
    // 下载中切走再回来:立即查一次,别等下一次轮询
    if (updateState.phase === 'downloading') tick()
  })
}

/**
 * 检查更新。`interactive = true` 时无论结果都给反馈(设置页手动检查用),静默检查只在新版本时弹窗。
 */
export async function checkAppUpdate({ interactive = false } = {}) {
  if (isIOSApp()) {
    const { checkIosUpdate } = await import('./iosUpdate')
    return checkIosUpdate(interactive)
  }
  // 只有 Android 壳能装 APK;Web 不打扰
  if (!isAndroidApp()) {
    if (interactive) ElMessage.warning(t('appUpdate.checkFailed'))
    return
  }
  const data = await fetchLatest()
  if (!data) {
    if (interactive) ElMessage.warning(t('appUpdate.checkFailed'))
    return
  }
  const shellVersion = await getAppVersion()
  // 旧安卓包仍支持手动热更。支持签名包的新壳只在 webUpdate.js 处理页面，不能降级到旧通道。
  const infoFromShell = await getWebInfo()
  const webInfo = infoFromShell?.signedUpdates ? null : infoFromShell
  const pageVersion = webInfo && webInfo.hot && webInfo.version ? webInfo.version : shellVersion
  const plan = chooseUpdate({
    shellVersion,
    pageVersion,
    apkLatest: data.version,
    minSupported: data.minSupported,
    web: webInfo ? data.web : null,
    webSupported: !!webInfo,
  })
  if (plan.kind === 'none') {
    if (interactive) ElMessage.success(t('appUpdate.latest'))
    return
  }
  if (plan.kind === 'unknown') {
    if (interactive) ElMessage.warning(t('appUpdate.checkFailed'))
    return
  }
  return presentAppUpdate(data, plan, { interactive })
}

/**
 * 把一次更新判定落到弹窗状态；`autoStart = true` 时直接开始下载，不再等弹窗里的「立即更新」。
 * 手动「下载更新」与后台自动下载都走这里，避免两套下载入口状态不一致。
 */
export async function presentAppUpdate(data, plan, { interactive = true, autoStart = false } = {}) {
  if (!data || !plan) return false
  if (plan.kind === 'web') {
    const web = data.web || {}
    const file = webFileName(web.version)
    if (!file || !web.url || !web.sha256) {
      if (interactive) ElMessage.warning(t('appUpdate.checkFailed'))
      return false
    }
    info = data
    fileName = file
    // 上次的下载还在跑 / 已经下好:接着用,别从头再拉整包;校验和由原生 applyWeb 把关
    const pending = await queryWebDownload()
    const sameFile = !!(pending && pending.file === fileName)
    const ready = sameFile && pending.status === 'SUCCESSFUL' && Number(pending.size) > 0
    const running = sameFile && ['PENDING', 'RUNNING', 'PAUSED'].includes(pending.status)
    if (pending && !running) cleanupWebs(ready ? fileName : '')
    hookResume()
    Object.assign(updateState, {
      visible: true,
      phase: 'available',
      kind: 'web',
      version: web.version,
      notes: web.notes || '',
      required: false,
      downloaded: ready,
      percent: 0,
      done: 0,
      total: 0,
      error: '',
    })
    if (running) resumeDownload('web')
    else if (autoStart) {
      if (ready) await installNow()
      else startDownload()
    }
    return true
  }
  if (plan.kind === 'apk') {
    const name = apkFileName(data.version)
    if (!name) return false
    info = data
    fileName = name
    // 上次的下载还在跑 / 已经下好:接着用,别从头再拉 54MB
    const pending = await queryApkDownload()
    const sameFile = !!(pending && pending.file === fileName)
    const ready = sameFile && pending.status === 'SUCCESSFUL' && Number(pending.size) >= MIN_APK_BYTES
    // 入队/跑着/等网络都算「在飞」:别清它的落盘文件,也别重复入队
    const running = sameFile && ['PENDING', 'RUNNING', 'PAUSED'].includes(pending.status)
    // 其他版本的安装包与残留任务没用了(原生在入队新下载时也会撤掉旧任务);
    // 查询失败(返回 null)时不清,免得把正在写的包当残留删掉
    if (pending && !running) cleanupApks(ready ? fileName : '')
    hookResume()
    Object.assign(updateState, {
      visible: true,
      phase: 'available',
      kind: 'apk',
      version: data.version,
      notes: data.notes || '',
      required: !!plan.required,
      downloaded: ready,
      percent: 0,
      done: 0,
      total: 0,
      error: '',
    })
    if (running) resumeDownload('apk')
    else if (autoStart) {
      if (ready) await installNow()
      else startDownload()
    }
    return true
  }
  return false
}

/** 把一次进度响应落到界面状态上(查询失败不算失败,继续等) */
function applyStatus(st) {
  if (!st) return
  const total = Number(st.total) || 0
  const done = Number(st.bytes) || 0
  if (done > 0) updateState.done = done
  if (total > 0) updateState.total = total
  const pct = downloadPercent(done, total)
  if (pct !== null) updateState.percent = pct
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
  pollResolve = null
}

/** 查一次进度;读到终态(成功/失败/任务没了)就结束轮询并把结果交回去 */
async function tick() {
  const st = pollScope === 'web' ? await queryWebDownload() : await queryApkDownload()
  if (!st) return
  applyStatus(st)
  if (st.status === 'SUCCESSFUL' || st.status === 'FAILED' || st.status === 'NONE') {
    const resolve = pollResolve
    stopPolling()
    if (resolve) resolve(st)
  }
}

/** 轮询到终态为止;锁屏时定时器会被系统挂起,回前台由 hookResume 补一次 */
function pollDownload(scope = 'apk') {
  pollScope = scope
  return new Promise((resolve) => {
    pollResolve = resolve
    pollTimer = setInterval(tick, POLL_MS)
    tick()
  })
}

/** 校验并应用 Web 资源包;原生校验通过后会切换页面根目录并重载整个 WebView */
async function applyWebNow() {
  if (!info || !info.web || !fileName) return
  Object.assign(updateState, { phase: 'applying', error: '' })
  try {
    await applyWeb({ file: fileName, sha256: info.web.sha256, version: info.web.version })
  } catch (e) {
    const code = String((e && e.message) || '')
    if (code.includes('file-missing')) updateState.downloaded = false
    updateState.phase = 'error'
    updateState.error = code.includes('file-missing') ? t('appUpdate.fileMissing') : t('appUpdate.webFailed')
  }
}

/** 开始应用内下载(系统托管):APK 完成后调起安装器,Web 资源包完成后自动校验并重载 */
export async function startDownload() {
  if (downloading || !info || !fileName) return
  const web = updateState.kind === 'web'
  downloading = true
  Object.assign(updateState, {
    phase: 'downloading',
    downloaded: false,
    percent: 0,
    done: 0,
    total: 0,
    error: '',
  })
  try {
    if (web) {
      if (!info.web || !info.web.url) throw new Error('missing-web')
      await startWebDownload({ url: serverUrl(info.web.url), file: fileName })
      const st = await pollDownload('web')
      if (st.status !== 'SUCCESSFUL') throw new Error(st.status)
      updateState.percent = 100
      await applyWebNow()
    } else {
      await startApkDownload({ url: serverUrl(info.url), file: fileName })
      const st = await pollDownload('apk')
      if (st.status !== 'SUCCESSFUL') throw new Error(st.status)
      // 系统下载器已按 Content-Length 校验过,这里再按「大小下限」兜一层(防错误页落盘)
      if (Number(st.size) < MIN_APK_BYTES) throw new Error('incomplete-apk')
      updateState.percent = 100
      await installNow()
    }
  } catch (e) {
    console.warn('[appUpdate] 下载更新包失败', e)
    updateState.phase = 'error'
    updateState.error = web ? t('appUpdate.webFailed') : t('appUpdate.failed')
  } finally {
    downloading = false
    stopPolling()
  }
}

/** 上次的下载还在跑(比如锁屏期间被系统续上):接着看进度,下完直接装/直接应用 */
async function resumeDownload(scope = 'apk') {
  if (downloading || !fileName) return
  const web = scope === 'web'
  downloading = true
  Object.assign(updateState, { phase: 'downloading', downloaded: false, error: '' })
  try {
    const st = await pollDownload(scope)
    if (web) {
      if (st.status === 'SUCCESSFUL' && Number(st.size) > 0) {
        updateState.percent = 100
        await applyWebNow()
      } else {
        updateState.phase = 'error'
        updateState.error = t('appUpdate.webFailed')
      }
      return
    }
    if (st.status === 'SUCCESSFUL' && Number(st.size) >= MIN_APK_BYTES) {
      updateState.percent = 100
      await installNow()
    } else {
      updateState.phase = 'error'
      updateState.error = t('appUpdate.failed')
    }
  } finally {
    downloading = false
    stopPolling()
  }
}

/** 调起系统安装器(缺授权时切到授权引导);Web 资源包通道则直接校验并应用 */
export async function installNow() {
  if (!fileName) return
  if (updateState.kind === 'web') {
    await applyWebNow()
    return
  }
  Object.assign(updateState, { phase: 'installer', error: '' })
  if (!(await canInstallApk())) {
    updateState.phase = 'permission'
    return
  }
  try {
    await installApk(fileName)
  } catch (e) {
    const code = String((e && e.message) || '')
    if (code.includes('install-permission')) {
      updateState.phase = 'permission'
      return
    }
    // 包不见了(系统清理缓存/用户删了):退回「立即更新」重新下,别让用户卡在错误页
    if (code.includes('file-missing')) updateState.downloaded = false
    updateState.phase = 'error'
    updateState.error = code.includes('file-missing') ? t('appUpdate.fileMissing') : t('appUpdate.noInstaller')
  }
}

/** 打开「安装未知应用」系统设置页 */
export async function openPermissionSettings() {
  try {
    await openInstallSettings()
  } catch (e) {
    console.warn('[appUpdate] 打不开安装授权页', e)
  }
}

/** 关掉弹窗;强制更新不给关 */
export function dismissUpdate() {
  if (updateState.required) return
  updateState.visible = false
  updateState.phase = 'idle'
}
