import { Capacitor } from '@capacitor/core'

// A receipt cannot authenticate. Web sessions retain it for status checks after logout.
const prefix = import.meta.env.IHOMY_IOS_STORE ? 'ihomy.store.v2.' : 'ihomy.privacy.v1.'
const scope = prefix + encodeURIComponent(import.meta.env.VITE_API_BASE || '/api') + '.'

export async function readSecret(key) {
  if (!Capacitor.isNativePlatform()) return localStorage.getItem(scope + key)
  const { SecureStorage } = await import('@aparajita/capacitor-secure-storage')
  return SecureStorage.get(scope + key)
}

export async function writeSecret(key, value) {
  if (!Capacitor.isNativePlatform()) {
    if (value == null) localStorage.removeItem(scope + key)
    else localStorage.setItem(scope + key, value)
    return
  }
  const { SecureStorage } = await import('@aparajita/capacitor-secure-storage')
  if (value == null) await SecureStorage.remove(scope + key)
  else await SecureStorage.set(scope + key, value)
}
