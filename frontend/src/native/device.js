import { registerPlugin } from '@capacitor/core'
import { App } from '@capacitor/app'
import { LocalNotifications } from '@capacitor/local-notifications'
import { isIOSApp } from '@/utils/platform'
import { biometricStatus } from './biometric'
import { healthNativeStatus } from './health'
import { appleHealthStatus } from './appleHealth'
import '../styles/device.css'

export const deviceBridge = registerPlugin('IhomyCall')
export function applyReading(result = {}) {
  const root = document.documentElement
  if (result.scale) root.style.setProperty('--reading-scale', String(Math.min(1.65, Math.max(1, Number(result.scale) || 1))))
  for (const key of ['motion', 'larger']) root.classList.toggle('device-' + key, localStorage.getItem('ihomy:' + key) === '1')
  root.classList.add('native-reading')
}
export async function inspectDevice() {
  const ios = isIOSApp()
  const [raw, app, health, bio, notifications] = await Promise.all([
    deviceBridge.deviceStatus().catch(() => ({})),
    App.getInfo().catch(() => ({})),
    (ios ? appleHealthStatus() : healthNativeStatus()).catch(() => null),
    biometricStatus(),
    LocalNotifications.checkPermissions().catch(() => ({})),
  ])
  applyReading(raw)
  return {
    ...raw,
    version: app.version,
    build: app.build,
    health: !health ? 'unknown' : !health.available ? 'unsupported' : ios ? 'available' : health.granted?.length ? 'granted' : 'available',
    biometric: bio?.available ? (bio.enrolled === false ? 'disabled' : 'available') : 'unsupported',
    notifications: notifications.display?.startsWith('prompt') ? 'prompt' : notifications.display,
  }
}
export async function installDevice() {
  const update = async () => applyReading(await deviceBridge.deviceStatus().catch(() => ({})))
  await App.addListener('appStateChange', ({ isActive }) => {
    if (isActive) update()
  })
  await update()
}
