import { Capacitor, registerPlugin } from '@capacitor/core'
import { App } from '@capacitor/app'
import { LocalNotifications } from '@capacitor/local-notifications'
import { Filesystem, Directory, Encoding } from '@capacitor/filesystem'
import { Share } from '@capacitor/share'
import { IhomyShare as inbox, readShareFile } from '@/native/shareInbox'
import { destination, validInbox } from './policy'

const bridge = registerPlugin('IhomyStore')
const native = Capacitor.getPlatform() === 'ios'
const id = 2102144
export const settings = () => bridge.settings()
export const setScope = (scope, prefs) =>
  native ? bridge.setScope({ scope, widgets: !!prefs.widgets, share: !!prefs.share }) : Promise.resolve()
export const syncSnapshot = (scope, items) => (native ? bridge.snapshot({ scope, items }) : Promise.resolve())
export async function pending(scope) {
  if (!native) return null
  const p = await inbox.getPending()
  return validInbox(p, scope, Date.now()) ? p : null
}
export async function readInbox(scope, receivedAt) {
  const p = await pending(scope)
  if (!p || p.receivedAt !== receivedAt) throw new Error('expired')
  return Promise.all(p.files.map(readShareFile))
}
export const discard = () => inbox.clearPending()
export async function timer(until, notify, body) {
  if (!native) return false
  await LocalNotifications.cancel({ notifications: [{ id }] }).catch(() => {})
  const activity = await bridge.timer({ until })
  if (notify && until > Date.now()) {
    const { display } = await LocalNotifications.requestPermissions()
    if (display !== 'granted') return false
    await LocalNotifications.schedule({
      notifications: [{ id, title: 'ihomy', body, schedule: { at: new Date(until) }, extra: { screen: 'timer' } }],
    })
  }
  return activity.active
}
export async function exportData(record) {
  const path = 'ihomy-' + Date.now() + '.json'
  const { uri } = await Filesystem.writeFile({
    path,
    directory: Directory.Cache,
    data: JSON.stringify(record, null, 2),
    encoding: Encoding.UTF8,
  })
  try {
    await Share.share({ files: [uri] })
  } finally {
    await Filesystem.deleteFile({ path, directory: Directory.Cache })
  }
}
export async function listen(go, resume) {
  if (!native) return
  const open = ({ url }) => {
    const target = destination(url)
    if (target) go(target)
  }
  await App.addListener('appUrlOpen', open)
  await App.addListener('appStateChange', (e) => {
    if (e.isActive) resume()
  })
  await LocalNotifications.addListener('localNotificationActionPerformed', (e) => {
    if (e.notification.id === id) go('/timer')
  })
  const launch = await App.getLaunchUrl()
  if (launch) open(launch)
}
