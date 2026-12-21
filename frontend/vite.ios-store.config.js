import { fileURLToPath } from 'node:url'
import { readFileSync } from 'node:fs'
import { defineConfig } from 'vite'
import { frontendConfig } from './vite.config.js'

// 保持 app 模式的 API 地址、资源和无 SW 行为。检查最终代码块，防止新增入口把更新器重新带回包内。
export default defineConfig((env) => {
  if (env.mode !== 'app' || env.command !== 'build') throw new Error('Use npm run ios:store:web')
  const config = frontendConfig(env, true)
  config.publicDir = false
  config.resolve.alias = {
    '@/stores/user': fileURLToPath(new URL('./store/session.js', import.meta.url)),
    '@/router': fileURLToPath(new URL('./store/router.js', import.meta.url)),
    ...config.resolve.alias,
  }
  config.plugins.push({
    name: 'ihomy-store-entry',
    transformIndexHtml: {
      order: 'pre',
      handler(html) {
        if (!html.includes('/src/main.js')) throw new Error('Review Store entry')
        return html.replace('/src/main.js', '/store/main.js')
      },
    },
  })
  config.plugins.push({
    name: 'ihomy-ios-store-audit',
    generateBundle(_, bundle) {
      for (const chunk of Object.values(bundle)) {
        if (chunk.type !== 'chunk') continue
        for (const id of Object.keys(chunk.modules)) {
          const path = id.replaceAll('\\', '/')
          if (
            /\/src\/(router\/|main\.js|App\.vue|views\/(?!Login\.vue|ResetPassword\.vue)|assets\/games\/|native\/(appleHealth|gameCache|emulatorCache|index|webUpdate|appUpdate|iosUpdate))/.test(
              path,
            )
          ) {
            this.error('Review module outside the Store allowlist: ' + id)
          }
          if (
            /\/src\/(native\/(appUpdate|webUpdate|iosUpdate|updater)\.js|components\/AppUpdateDialog\.vue)/.test(id.replaceAll('\\', '/'))
          ) {
            this.error('Unexpected update module in iOS Store build: ' + id)
          }
        }
      }
      for (const name of ['icon-96.png', 'apple-touch.png']) {
        const fileName = 'app-icons/window-dark/' + name
        this.emitFile({ type: 'asset', fileName, source: readFileSync(new URL('./public/' + fileName, import.meta.url)) })
      }
      this.emitFile({
        type: 'asset',
        fileName: 'ios-store.json',
        source: JSON.stringify({ channel: 'ios-store', version: JSON.parse(config.define.__APP_VERSION__) }),
      })
    },
  })
  return config
})
