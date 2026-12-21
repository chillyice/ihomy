import { defineStore } from 'pinia'
import { Capacitor } from '@capacitor/core'
import request from '@/api/request'
import { version } from './policy'

const scope = 'ihomy.store.v2.' + encodeURIComponent(import.meta.env.VITE_API_BASE || '/api') + '.'
const native = Capacitor.getPlatform() === 'ios'
const memory = new Map()
let writes = Promise.resolve()
export async function readSecret(key) {
  if (!native) return memory.get(key)
  const { SecureStorage } = await import('@aparajita/capacitor-secure-storage')
  return SecureStorage.get(scope + key)
}
export function writeSecret(key, value) {
  writes = writes
    .catch(() => {})
    .then(async () => {
      if (!native) {
        memory.set(key, value)
        return
      }
      const { SecureStorage } = await import('@aparajita/capacitor-secure-storage')
      if (value == null) await SecureStorage.remove(scope + key)
      else await SecureStorage.set(scope + key, value)
    })
  return writes
}
export const useUserStore = defineStore('storeSession', {
  state: () => ({ token: '', refreshToken: '', userInfo: null, generation: 0 }),
  getters: { isLoggedIn: (s) => !!s.token, mustChangePassword: (s) => !!s.userInfo?.mustChangePassword },
  actions: {
    async ensureUserInfo() {
      const saved = await readSecret('session').catch(() => null)
      if (saved && !this.token) {
        try {
          const data = JSON.parse(saved)
          if (data.user?.id && data.accessToken) this.accept(data)
        } catch {
          await writeSecret('session', null)
        }
      }
    },
    accept(data) {
      this.userInfo = data.user
      this.refreshToken = data.refreshToken
      this.token = data.accessToken
      return data
    },
    async authenticate(job) {
      const current = this.generation
      const data = await job
      if (current !== this.generation) throw new Error('expired')
      await writeSecret('session', JSON.stringify(data))
      if (current !== this.generation) throw new Error('expired')
      return this.accept(data)
    },
    login(body) {
      return this.authenticate(request.post('/auth/login', body))
    },
    register(account) {
      return request.post('/public/store/register', { account, version })
    },
    refresh() {
      return this.authenticate(request.post('/auth/refresh', { refreshToken: this.refreshToken }))
    },
    switchFamily(familyId) {
      return this.authenticate(request.post('/auth/family/switch', { familyId, setDefault: false }))
    },
    changePassword(body) {
      return this.authenticate(request.put('/profile/password', body))
    },
    logout() {
      const token = this.token
      if (token)
        request.post('/auth/logout', { refreshToken: this.refreshToken }, { headers: { Authorization: 'Bearer ' + token } }).catch(() => {})
      this.generation++
      this.token = ''
      this.userInfo = null
      this.refreshToken = ''
      return writeSecret('session', null)
    },
  },
})
