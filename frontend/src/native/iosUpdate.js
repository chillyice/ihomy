// 个人签名版只检查更新。GitHub 构建页由本人确认后打开，IPA 仍在电脑上签名安装。
import { App } from '@capacitor/app'
import { Browser } from '@capacitor/browser'
import { ElMessage, ElMessageBox } from '@/utils/overlayFeedback'
import { IOS_REPO, iosBuildUrl, iosCandidates } from '@/utils/appUpdate'
import i18n from '@/i18n'
import { getAppVersion } from './version'
import { onWifi } from './wifi'

const t = (key, params) => i18n.global.t(key, params)
const AUTO = 'ihomy:ios:checkUpdates'
const LAST = 'ihomy:ios:lastUpdateCheck'
const DAY = 24 * 60 * 60 * 1000
let listening = false
let pending = null

export function iosAutoCheckEnabled() {
  try {
    return localStorage.getItem(AUTO) !== '0'
  } catch {
    return false
  }
}

export function setIosAutoCheck(enabled) {
  localStorage.setItem(AUTO, enabled ? '1' : '0')
}

// 使用独立、匿名的公开请求，禁止携带 ihomy 登录态、Cookie 和当前页面地址。
async function github(path, signal) {
  const res = await fetch('https://api.github.com/repos/' + IOS_REPO + '/actions/' + path, {
    credentials: 'omit',
    referrerPolicy: 'no-referrer',
    redirect: 'error',
    signal,
  })
  if (!res.ok) throw new Error('github-unavailable')
  return res.json()
}

export async function findIosUpdate() {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), 10000)
  try {
    const [current, data] = await Promise.all([getAppVersion(), github('artifacts?per_page=30', controller.signal)])
    if (!Array.isArray(data?.artifacts)) throw new Error('invalid-artifacts')
    // 无新版时只需一次请求。限制额外查询次数，允许略过正在运行或失败的构建。
    const candidates = iosCandidates(current, data.artifacts)
    for (const candidate of candidates.slice(0, 3)) {
      const run = await github('runs/' + candidate.ref.id, controller.signal)
      const url = iosBuildUrl(candidate, run)
      if (url) return { version: candidate.version, url }
    }
    return null
  } finally {
    clearTimeout(timer)
  }
}

export async function openIosUpdate(update) {
  if (!update || !update.url) return false
  try {
    await ElMessageBox.confirm(t('appUpdate.iosInstructions'), t('appUpdate.title', { version: update.version }), {
      confirmButtonText: t('appUpdate.iosOpenBuild'),
      cancelButtonText: t('appUpdate.later'),
      type: 'info',
    })
  } catch {
    return false
  }
  await Browser.open({ url: update.url })
  return true
}

async function check(request) {
  try {
    const update = await findIosUpdate()
    if (!request.interactive && (!iosAutoCheckEnabled() || document.hidden || !(await onWifi()))) return
    if (!update) {
      if (request.interactive) ElMessage.info(t('appUpdate.iosNoUpdate'))
      return
    }
    await openIosUpdate(update)
  } catch {
    if (request.interactive) ElMessage.warning(t('appUpdate.checkFailed'))
  }
}

export function checkIosUpdate(interactive = false) {
  if (!listening) {
    listening = true
    App.addListener('appStateChange', ({ isActive }) => {
      if (isActive) checkIosUpdate()
    }).catch(() => {})
  }
  if (pending) {
    if (interactive) pending.interactive = true
    return pending.promise
  }
  try {
    const now = Date.now()
    const age = now - Number(localStorage.getItem(LAST))
    if (!interactive && (!iosAutoCheckEnabled() || (age >= 0 && age < DAY) || navigator.onLine === false)) return
    localStorage.setItem(LAST, String(now))
  } catch {
    if (!interactive) return
  }
  pending = { interactive }
  pending.promise = check(pending).finally(() => {
    pending = null
  })
  return pending.promise
}
