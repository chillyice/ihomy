// Android / iOS 与签名页面更新使用相同资源包。Web 仍走 Vite 原来的静态资源管线。
import { createHash } from 'node:crypto'
import { cpSync, mkdirSync, readFileSync, readdirSync, unlinkSync, writeFileSync } from 'node:fs'
import { extname, join, relative, resolve } from 'node:path'

const hash = (data) => createHash('sha256').update(data).digest('hex')
const slash = (path) => path.replaceAll('\\', '/')
const pinball = 'mini-games/space-cadet/'
const engines = ['SpaceCadetPinball.data', 'SpaceCadetPinball.wasm']
const largeFile = 1024 * 1024
// 按素材来源路径稳定分桶：替换某个素材只改变所在包的哈希，其它包保持原样，升级时无需重下。
// 桶数固定，避免增删素材改变分界让后面的包一起失效。大文件单独成包。
const packBuckets = { homestead: 16 }
const defaultBuckets = 4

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
  let root, publicDir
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
    writeBundle({ dir }) {
      // 只筛选副本；壳构建不再删除 dev / Web 构建正在使用的 public 子目录。
      cpSync(publicDir, dir, {
        recursive: true,
        filter(path) {
          const key = slash(relative(publicDir, path))
          return !['ruffle', 'emulatorjs'].includes(key) && !engines.some((file) => key === pinball + file)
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
      writeFileSync(join(out, 'manifest.json'), manifest)
      for (const file of readdirSync(out)) {
        if (/^[a-f0-9]{64}\.bin$/.test(file) && !current.has(file)) unlinkSync(join(out, file))
      }
      console.log('[game-assets] ' + files.size + ' assets in ' + current.size + ' external packs')
    },
  }
}
