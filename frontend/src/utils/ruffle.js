// Ruffle(Flash 模拟器)运行时懒加载:脚本标签加载自托管文件 /ruffle/ruffle.js,
// 供「本地 Flash 播放器」与「导入的 swf 小游戏」共用。单例 promise,避免重复注入脚本。
import { isIOS } from '@/utils/platform'
import { serverUrl } from '@/utils/assetUrl'

let rufflePromise = null

/** Ruffle 加载参数。默认走 wgpu(WebGL2)后端;iPadOS/Safari 上 wgpu 建帧缓冲时会被
 *  WebKit 判为显存不足并 panic(Out of Memory),故 iOS/iPadOS 一律换 canvas 软件渲染
 *  (Flash 5 时代的小游戏足够流畅,且完全不占用 WebGL 显存)。 */
export function ruffleLoadOptions(url, ios = isIOS()) {
  const options = { url }
  if (ios) options.preferredRenderer = 'canvas'
  return options
}

export function loadRuffle() {
  if (typeof window.RufflePlayer?.newest === 'function') return Promise.resolve(window.RufflePlayer)
  if (!rufflePromise) {
    rufflePromise = new Promise((resolve, reject) => {
      const s = document.createElement('script')
      // ruffle.js 文件名不带内容哈希且 nginx 给 7 天强缓存,而它内部引用的 wasm 文件名带哈希。
      // 升级 Ruffle 后旧脚本会去请求新构建已删掉的旧 wasm 而报错,故用版本号破缓存。
      // 壳内不打包运行时(省 28MB):wasm 从生产域名取(需服务端给 /ruffle/ 放 CORS);Web 端 serverUrl 原样返回
      s.src = `${serverUrl('/ruffle/ruffle.js')}?v=${__APP_VERSION__}`
      const fail = () => {
        s.remove()
        reject(new Error('Ruffle runtime load failed'))
      }
      s.onload = () => {
        if (typeof window.RufflePlayer?.newest === 'function') resolve()
        else fail()
      }
      s.onerror = fail
      document.head.appendChild(s)
    })
      .then(() => {
        try {
          const cfg = window.RufflePlayer.config || (window.RufflePlayer.config = {})
          cfg.publicPath = serverUrl('/ruffle')
        } catch (e) {
          // 脚本按自身 src 自动推导 publicPath,显式设置失败也不致命
        }
        return window.RufflePlayer
      })
      .catch((error) => {
        // 网络恢复后可重新加载，不让单例永久停在第一次失败。
        rufflePromise = null
        throw error
      })
  }
  return rufflePromise
}
