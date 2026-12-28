import { effectScope, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import i18n from '@/i18n'
import { useUserStore } from '@/stores/user'
import { clockText, timeLeft } from './recipeSteps'

// 仅本机保留提醒索引。系统挂起页面时，回来按截止时间对账，不补播过期语音。
export const dishKey = 'ihomy:kitchen:dishes'
const tasks = ref([])
let user,
  timeout,
  installed = false
export const tDish = (key, vars) => i18n.global.t('kitchen.guide.' + key, vars)
function scope() {
  return user.isLoggedIn ? user.userInfo?.id + ':' + user.userInfo?.familyId : 'guest'
}
export function orderedDishes(rows, now) {
  const rank = (r) => (r.end === 0 && r.left > 0 ? Infinity : r.end)
  return rows
    .filter(
      (r) =>
        r &&
        Number.isSafeInteger(r.at) &&
        r.at >= now - 604800000 &&
        r.at <= now + 300000 &&
        /^\d+$/.test(r.id) &&
        typeof r.name === 'string' &&
        Number.isInteger(r.step) &&
        r.step >= 0 &&
        r.step <= 9999 &&
        Number.isInteger(r.left) &&
        r.left >= 0 &&
        r.left <= 86400 &&
        Number.isSafeInteger(r.end) &&
        r.end >= 0 &&
        r.end <= r.at + 86400000,
    )
    .sort((a, b) => rank(a) - rank(b))
    .slice(0, 12)
}
export function dishList(now = Date.now()) {
  return orderedDishes(tasks.value, now)
}
export function dishLabel(row, now, duration = clockText) {
  const seconds = row.end ? timeLeft(row.end, now) : row.left
  return tDish(!seconds ? 'dishDone' : row.end ? 'dishRunning' : 'dishPaused', { name: row.name, n: row.step + 1, time: duration(seconds) })
}
function write() {
  try {
    if (tasks.value.length) localStorage.setItem(dishKey, JSON.stringify({ scope: scope(), rows: tasks.value }))
    else localStorage.removeItem(dishKey)
  } catch {
    /* 无本地存储时当前页面仍可倒计时 */
  }
}
function reload() {
  try {
    const data = JSON.parse(localStorage.getItem(dishKey))
    tasks.value = data?.scope === scope() && Array.isArray(data.rows) ? orderedDishes(data.rows, Date.now()) : []
  } catch {
    tasks.value = []
  }
  check()
}
export function installDishes() {
  if (installed) return
  installed = true
  user = useUserStore()
  // 退出厨房页面后仍要响应登出及切换家庭。
  effectScope(true).run(() =>
    watch(
      scope,
      () => {
        tasks.value = []
        write()
        clearTimeout(timeout)
      },
      { flush: 'sync' },
    ),
  )
  window.addEventListener('storage', (e) => {
    if (e.key === dishKey || e.key === null) reload()
  })
  document.addEventListener('visibilitychange', check)
  reload()
}
export function canNotify() {
  return typeof Notification !== 'undefined' && window.isSecureContext && Notification.permission === 'granted'
}
export async function requestDishAlerts() {
  try {
    if (typeof Notification !== 'undefined' && window.isSecureContext && Notification.permission === 'default')
      await Notification.requestPermission()
  } catch {
    /* 浏览器可能禁止通知 */
  }
  return canNotify()
}
async function notify(row, now) {
  const body = dishLabel(row, now)
  if (!document.hidden) ElMessage.warning({ message: body, duration: 7000 })
  if (!canNotify()) return
  const options = { body, tag: 'ihomy-dish-' + row.id, data: { link: '/kitchen/recipe/' + row.id } }
  try {
    const reg = await navigator.serviceWorker?.getRegistration()
    if (!tasks.value.some((r) => r.id === row.id && r.end === row.end)) return
    if (reg?.showNotification) await reg.showNotification(tDish('dishes'), options)
    else new Notification(tDish('dishes'), options)
  } catch {
    /* 前台文字提醒仍可用 */
  }
}
function check() {
  clearTimeout(timeout)
  const now = Date.now()
  let next = Infinity
  let dirty = false
  for (const row of dishList(now)) {
    if (!row.end || row.notified) continue
    if (row.end > now) {
      next = Math.min(next, row.end)
      continue
    }
    row.notified = true
    dirty = true
    if (now - row.end <= 3600000) notify(row, now)
  }
  if (dirty) write()
  if (Number.isFinite(next)) timeout = setTimeout(check, Math.max(1, next - now))
}
export function trackDish(recipe, state) {
  installDishes()
  const id = String(recipe.id)
  const old = tasks.value.find((r) => r.id === id)
  const next = tasks.value.filter((r) => r.id !== id)
  if (state && state.step >= 0 && state.owner >= 0) {
    const row = { id, name: String(recipe.name).slice(0, 48), step: state.owner, end: state.end, left: state.left, at: Date.now() }
    row.notified = old?.end === row.end ? old.notified : row.end <= row.at
    next.unshift(row)
  } else if (!old) return
  tasks.value = next.slice(0, 12)
  write()
  check()
}
