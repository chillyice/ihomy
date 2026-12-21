import { ref, watch } from 'vue'
import { LocalNotifications as alerts } from '@capacitor/local-notifications'
import { App } from '@capacitor/app'
import { ElMessage } from 'element-plus'
import { isIOSApp } from '@/utils/platform'
import { useUserStore } from '@/stores/user'
import i18n from '@/i18n'
import { deviceBridge } from './device'
import { play } from './haptics'

const KEY = 'ihomy:kitchenTimer'
const id = 2147483631
const t = i18n.global.t
export const until = ref(0)
let installed = false,
  alarm,
  queue = Promise.resolve()
export function household(user) {
  const info = user.userInfo
  return user.isLoggedIn && info?.id && info.familyId ? info.id + ':' + info.familyId : ''
}
export function restored(raw, owner, now) {
  try {
    const state = JSON.parse(raw)
    return owner && state?.owner === owner && state.end > now && state.end <= now + 21600000 ? Number(state.end) : 0
  } catch {
    return 0
  }
}
function reconcile(end, ask = false) {
  clearTimeout(alarm)
  until.value = end
  const owner = household(useUserStore())
  if (end) {
    localStorage.setItem(KEY, JSON.stringify({ owner, end }))
    alarm = setTimeout(check, Math.max(0, end - Date.now()))
  } else localStorage.removeItem(KEY)
  queue = queue
    .catch(() => {})
    .then(async () => {
      if (isIOSApp()) await deviceBridge.kitchenTimer({ until: end }).catch(() => {})
      if (end === 0) {
        await alerts.cancel({ notifications: [{ id }] }).catch(() => {})
        return
      }
      try {
        let access = await alerts.checkPermissions()
        if (ask && access.display.startsWith('prompt')) access = await alerts.requestPermissions()
        if (end !== until.value || end <= Date.now() || owner !== household(useUserStore())) return
        if (access.display !== 'granted') throw new Error('notifications')
        if (!ask) {
          const pending = await alerts.getPending()
          if (pending.notifications?.some((p) => p.id === id && new Date(p.schedule?.at).getTime() === end)) return
        }
        await alerts.schedule({
          notifications: [
            {
              id,
              title: 'ihomy',
              body: t('device.finished'),
              schedule: { at: new Date(end), allowWhileIdle: true },
              extra: { link: '/kitchen' },
            },
          ],
        })
      } catch {
        if (ask) ElMessage.warning(t('device.silent'))
      }
    })
}
function check() {
  if (until.value && until.value <= Date.now()) {
    reconcile(0)
    ElMessage.success(t('device.finished'))
    play('success')
  } else reconcile(until.value)
}
export function setTimer(minutes) {
  if (!household(useUserStore()) || !Number.isInteger(minutes) || minutes < 0 || minutes > 360) return
  reconcile(minutes ? Date.now() + minutes * 60000 : 0, true)
  play('tap')
}
export function installTimer() {
  if (installed) return
  installed = true
  const user = useUserStore()
  watch(
    () => household(user),
    (owner) => reconcile(restored(localStorage.getItem(KEY), owner, Date.now())),
    { immediate: true, flush: 'sync' },
  )
  return App.addListener('appStateChange', ({ isActive }) => {
    if (isActive) check()
  })
}
