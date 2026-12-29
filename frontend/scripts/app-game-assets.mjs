// Android / iOS 与签名页面更新使用相同资源包。Web 仍走 Vite 原来的静态资源管线。
import { createHash } from 'node:crypto'
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, unlinkSync, writeFileSync } from 'node:fs'
import { extname, join, relative, resolve } from 'node:path'

const hash = (data) => createHash('sha256').update(data).digest('hex')
const slash = (path) => path.replaceAll('\\', '/')
const pinball = 'mini-games/space-cadet/'
const engines = ['SpaceCadetPinball.data', 'SpaceCadetPinball.wasm']
const externalFiles = ['ruffle', 'emulatorjs', ...engines.map((file) => pinball + file)]
const largeFile = 1024 * 1024
// 按素材来源路径稳定分桶：替换某个素材只改变所在包的哈希，其它包保持原样，升级时无需重下。
// 桶数固定，避免增删素材改变分界让后面的包一起失效。大文件单独成包。
const packBuckets = { homestead: 16 }
const defaultBuckets = 4

// 网页和壳共用 dist。直接 cap copy / sync 时，不能把刚构建的整站连同大游戏复制进安装包。
// sync 会捕获 copy 的异常并继续更新原生工程，因此两个入口都要在复制前检查。
export function checkAppGameAssets(dir, platform) {
  const has = (file) => existsSync(join(dir, file))
  const unexpected = ['sw.js', ...externalFiles].find(has)
  if (unexpected) throw new Error('App 不应包含 ' + unexpected + '，请先运行 npm run app:build')
  if (platform === 'ios' && has('ios-store.json')) return
  const manifest = has('game-assets.json') && JSON.parse(readFileSync(join(dir, 'game-assets.json'), 'utf8'))
  if (!manifest?.groups?.['space-cadet']?.length) throw new Error('缺少小游戏外置资源清单，请先运行 npm run app:build')
}

if (process.argv[1] === import.meta.filename) {
  checkAppGameAssets(process.env.CAPACITOR_WEB_DIR || 'dist', process.env.CAPACITOR_PLATFORM_NAME)
}

// 顺序拼接、由壳内清单记录边界，避免为数百张小图逐个发请求，也不用解压任意远程路径。
export function makeGamePacks(files, emit) {
  const grouped = new Map()
  for (const file of files.values()) {
    if (!grouped.has(file.group)) grouped.set(file.group, [])
    grouped.get(file.group).push(file)
  }
  const groups = {}
  for (const group of [...grouped.keys()].sort()) {
    const count = packBuckets[group] ?? defaultBuckets
    const buckets = new Map()
    for (const file of grouped.get(group)) {
      const key = file.key ?? file.name
      const bucket = file.data.length > largeFile ? 'file:' + key : String(parseInt(hash(key).slice(0, 8), 16) % count)
      if (!buckets.has(bucket)) buckets.set(bucket, [])
      buckets.get(bucket).push(file)
    }
    const packs = []
    for (const bucket of [...buckets.keys()].sort()) {
      const parts = buckets.get(bucket).sort((a, b) => ((a.key ?? a.name) < (b.key ?? b.name) ? -1 : 1))
      const data = Buffer.concat(parts.map((part) => part.data))
      const sha256 = hash(data)
      emit(sha256, data)
      const entries = parts.map(({ name, data, usage }) => (usage ? [name, data.length, usage] : [name, data.length]))
      packs.push({ sha256, bytes: data.length, files: entries })
    }
    groups[group] = packs
  }
  return groups
}

export function appGameAssets(version, packDir = 'dist-game-assets') {
  let root, publicDir, includeLargeGames
  const files = new Map()
  function register(group, path, usage) {
    const data = readFileSync(path)
    const name = group + '_' + hash(data).slice(0, 24) + extname(path)
    const key = slash(relative(root, path))
    const existing = files.get(name)
    if (existing) {
      // 内容相同的多个引用共用一份缓存，稳定键取字典序最小的来源路径。
      if (key < existing.key) existing.key = key
      if (usage) existing.usage = usage
    } else {
      files.set(name, { group, key, name, data, usage })
    }
    return name
  }
  function gameFile(path, usage) {
    const match = /^src\/assets\/games\/([a-z0-9-]+)\/.+\.(webp|svg|png|jpe?g|avif|gif|mp3|wav|ogg)$/i.exec(slash(relative(root, path)))
    if (match && match[1] !== 'icons') return register(match[1], path, usage)
  }
  return {
    name: 'ihomy-app-game-assets',
    apply: 'build',
    enforce: 'pre',
    config: () => ({ build: { copyPublicDir: false } }),
    configResolved(config) {
      root = config.root
      publicDir = config.publicDir
      includeLargeGames = config.env?.VITE_APP_LARGE_GAMES === '1'
    },
    // 构建器会预先遍历动态导入。精简版直接复用大厅模块，避免编译未启用的页面和图集。
    resolveId(source) {
      if (!includeLargeGames && slash(source).endsWith('/views/games/Homestead.vue')) {
        return slash(resolve(root, 'src/views/games/Games.vue'))
      }
    },
    buildStart() {
      files.clear()
      for (const file of engines) register('space-cadet', join(publicDir, pinball, file), file)
    },
    // 在 Vite 的小文件内联之前接管静态 import 和 import.meta.glob 的 URL 模块。
    load(id) {
      if (!id.includes('/assets/games/')) return
      const name = gameFile(id.split('?')[0])
      if (name) return "import { gameAssetUrl } from '@/native/gameCache'; export default gameAssetUrl(" + JSON.stringify(name) + ')'
    },
    transform(code, id) {
      if (!/\.(vue|css)$/.test(id) || !code.includes('url(')) return
      const output = code.replace(/url\((['"]?)([^'")]*assets\/games\/[^'")]+)\1\)/g, (original, _, path) => {
        const absolute = path.startsWith('@/') ? resolve(root, 'src', path.slice(2)) : resolve(id, '..', path)
        const name = gameFile(absolute, 'css')
        return name ? 'var(--game-' + name.split('.')[0] + ')' : original
      })
      if (output !== code) return { code: output, map: null }
    },
    writeBundle({ dir }, bundle) {
      // Vite 可能在消除未启用的路由前解析过素材。不要为已裁掉的游戏再生成下载包。
      if (!includeLargeGames) {
        for (const [name, file] of files) {
          if (file.group === 'homestead') files.delete(name)
        }
      }
      for (const asset of Object.values(bundle)) {
        if (
          !includeLargeGames &&
          asset.type === 'chunk' &&
          asset.moduleIds.some((id) => slash(id).endsWith('/views/games/Homestead.vue'))
        ) {
          throw new Error('默认 App 不应打入瓦舍炊烟页面')
        }
        if (asset.type !== 'asset') continue
        const game = asset.originalFileNames?.find((path) => /(?:^|\/)src\/assets\/games\/(?!icons\/)/.test(slash(path)))
        if (game) throw new Error('小游戏素材未外置：' + game)
      }
      // 只筛选副本；壳构建不再删除 dev / Web 构建正在使用的 public 子目录。
      cpSync(publicDir, dir, {
        recursive: true,
        filter(path) {
          const key = slash(relative(publicDir, path))
          return !externalFiles.includes(key)
        },
      })
      const out = join(root, packDir)
      mkdirSync(out, { recursive: true })
      const current = new Set()
      const groups = makeGamePacks(files, (digest, buffer) => {
        current.add(digest + '.bin')
        writeFileSync(join(out, digest + '.bin'), buffer)
      })
      const manifest = JSON.stringify({ version, groups })
      writeFileSync(join(dir, 'game-assets.json'), manifest)
      checkAppGameAssets(dir)
      writeFileSync(join(out, 'manifest.json'), manifest)
      for (const file of readdirSync(out)) {
        if (/^[a-f0-9]{64}\.bin$/.test(file) && !current.has(file)) unlinkSync(join(out, file))
      }
      console.log('[game-assets] ' + files.size + ' assets in ' + current.size + ' external packs')
    },
  }
}
