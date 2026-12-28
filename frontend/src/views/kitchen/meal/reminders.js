import { hostSession, isHostedPage } from '@/native/hostSession'
import request from '@/api/request'
import { requestDishAlerts } from '../dishTasks'

export function planFor(m) {
  return {
    day: m.day,
    slot: m.slot,
    revision: m.revision,
    primaryDevice: m.primaryDevice || '',
    alarms:
      m.status === 'DONE'
        ? []
        : m.alarms
            .filter((a) => a.end > 0)
            .map((a) => ({
              id: a.id,
              end: a.end,
              interval: a.interval || 0,
              repeats: a.repeats || 0,
              label: [m.dishes.find((d) => d.id === a.dishId)?.recipe.name, a.label].filter(Boolean).join(' · ').slice(0, 100),
            })),
  }
}
export function occurrences(p) {
  return p.alarms.flatMap((a) =>
    Array.from({ length: 1 + Math.min(a.repeats, 20) }, (_, i) => ({ ...a, end: a.end + i * a.interval * 1000 })),
  )
}
export async function nativeDevice() {
  if (!isHostedPage) return null
  try {
    return (await hostSession('mealDevice'))?.device
  } catch {
    return null
  }
}
async function worker(kind, params = {}) {
  const target = (await navigator.serviceWorker?.getRegistration())?.active
  if (!target) return false
  return new Promise((resolve) => {
    const channel = new MessageChannel()
    const timeout = setTimeout(() => {
      channel.port1.close()
      resolve(false)
    }, 2500)
    channel.port1.onmessage = ({ data }) => {
      clearTimeout(timeout)
      channel.port1.close()
      resolve(data === true)
    }
    target.postMessage({ channel: 'ihomy-meal', kind, ...params }, [channel.port2])
  })
}
export async function syncNotifications(m, device, owner, title) {
  const p = planFor(m)
  if (isHostedPage) {
    const reply = await hostSession('mealAlerts', '', null, JSON.stringify(p))
    return reply?.scheduled ? 'nativeAlerts' : 'alertError'
  }
  const key = p.day + ':' + p.slot
  const active = p.primaryDevice === device
  const ok = await worker('plan', {
    owner,
    plan: { key, revision: p.revision, title, url: '/kitchen/meal?day=' + p.day + '&slot=' + p.slot, alarms: active ? occurrences(p) : [] },
  })
  if (active && p.alarms.length && window.Notification?.permission !== 'granted') return 'alertError'
  return ok ? 'workerAlerts' : 'pageAlerts'
}
export async function subscribePush(device, interactive) {
  if (isHostedPage) return false
  if (interactive) await requestDishAlerts()
  if (window.Notification?.permission !== 'granted') return false
  const reg = await navigator.serviceWorker?.getRegistration()
  if (!reg?.pushManager) return false
  const key = await request.get('/kitchen/meals/push')
  if (!key || typeof key !== 'string') return false
  let sub = await reg.pushManager.getSubscription()
  if (!sub && interactive) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key })
  if (!sub) return false
  return await request.post('/kitchen/meals/push', { device, token: sub.endpoint })
}
export async function stopPush(device) {
  await request.post('/kitchen/meals/push', { device, token: '' })
  const reg = await navigator.serviceWorker?.getRegistration()
  const sub = await reg?.pushManager?.getSubscription()
  if (sub) await sub.unsubscribe()
}
export async function dueNotification(title, body, tag, mode) {
  if (isHostedPage || window.Notification?.permission !== 'granted') return
  if (mode === 'workerAlerts' && (await worker('due'))) return
  const reg = await navigator.serviceWorker?.getRegistration()
  if (reg) await reg.showNotification(title, { body, tag })
  else new Notification(title, { body, tag })
}
