import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { setBootTokens } from '@/stores/user'
import { readTokens } from '@/native/secureStore'
import { installCredentialShim } from '@/native/credentials'
import i18n, { ensureLocale } from '@/i18n'
import 'element-plus/es/components/message/style/css'
import router from './router'
import Shell from './Shell.vue'
import { messages } from './messages'
import './store.css'

async function start() {
  installCredentialShim()
  const [tokens] = await Promise.all([readTokens(), ensureLocale(i18n.global.locale.value)])
  setBootTokens(tokens)
  for (const [locale, store] of Object.entries(messages)) i18n.global.mergeLocaleMessage(locale, { store })
  const app = createApp(Shell)
  app.use(createPinia()).use(i18n).use(router)
  await router.isReady()
  app.mount('#app')
}
start()
