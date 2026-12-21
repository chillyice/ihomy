import { defineConfig } from 'vite'
import { frontendConfig } from './vite.config.js'

// 保持 app 模式的 API 地址、资源和无 SW 行为。检查最终代码块，防止新增入口把更新器重新带回包内。
export default defineConfig((env) => {
  if (env.mode !== 'app' || env.command !== 'build') throw new Error('Use npm run ios:store:web')
  const config = frontendConfig(env, true)
  config.plugins.push({
    name: 'ihomy-ios-store-audit',
    generateBundle(_, bundle) {
      for (const chunk of Object.values(bundle)) {
        if (chunk.type !== 'chunk') continue
        for (const id of Object.keys(chunk.modules)) {
          if (
            /\/src\/(native\/(appUpdate|webUpdate|iosUpdate|updater)\.js|components\/AppUpdateDialog\.vue)/.test(id.replaceAll('\\', '/'))
          ) {
            this.error('Unexpected update module in iOS Store build: ' + id)
          }
        }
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
