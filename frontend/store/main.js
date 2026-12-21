import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { deployment, recognizedServer } from './policy'
import { installCredentialShim } from '@/native/credentials'
import i18n, { ensureLocale } from '@/i18n'
import 'element-plus/es/components/message/style/css'
import router from './router'
import Shell from './Shell.vue'
import { messages } from './messages'
import './store.css'

async function start() {
  installCredentialShim()
  await ensureLocale(i18n.global.locale.value)
  for (const [locale, store] of Object.entries(messages)) i18n.global.mergeLocaleMessage(locale, { store })
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), 12000)
  try {
    const res = await fetch((import.meta.env.VITE_API_BASE || '/api') + '/public/store/policy', {
      credentials: 'omit',
      cache: 'no-store',
      signal: controller.signal,
    })
    const { data } = await res.json()
    if (!res.ok || !recognizedServer(data)) throw new Error('deployment')
    Object.assign(deployment, data)
  } catch {
    const root = document.querySelector('#app')
    const retry = document.createElement('button')
    retry.textContent = i18n.global.t('store.refresh')
    retry.onclick = () => window.location.reload()
    const block = document.createElement('main')
    block.append(i18n.global.t('store.offline'), retry)
    root.replaceChildren(block)
    return
  } finally {
    clearTimeout(timer)
  }
  const app = createApp(Shell)
  app.use(createPinia()).use(i18n).use(router)
  await router.isReady()
  app.mount('#app')
}
start()
