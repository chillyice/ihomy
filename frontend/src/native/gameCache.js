// 仅使用系统缓存区内自己的子目录。存档、账号、页面更新和用户导入的文件均在其他位置。
import { Capacitor, CapacitorHttp } from '@capacitor/core'
import { Directory, Filesystem } from '@capacitor/filesystem'
import { serverUrl } from '@/utils/assetUrl'
import { bytesToBase64, bytesToHex } from '@/utils/tools/bytes'
import { clearEmulatorCache, emulatorCacheUsage } from './emulatorCache'

const directory = Directory.Cache
const root = 'ihomy-game-assets'
const assetName = /^([a-z0-9-]+)_[a-f0-9]{24}\.[a-z0-9]+$/
const urls = new Map()
let queue = Promise.resolve()

// 清理和下载不能交错。多个入口同时打开同一游戏，后一个只需重新读本机目录。
function exclusive(work) {
  const result = queue.then(work)
  queue = result.catch(() => {})
  return result
}

async function inventory() {
  try {
    const { files } = await Filesystem.readdir({ directory, path: root })
    return files.filter((file) => file.type === 'file' && assetName.test(file.name))
  } catch (error) {
    if (error.code === 'OS-PLUG-FILE-0008') return []
    throw error
  }
}

export function listGameCache() {
  return exclusive(async () => {
    const [files, emulator] = await Promise.all([inventory(), emulatorCacheUsage()])
    const groups = new Map()
    for (const { name, size } of files) {
      const group = name.split('_')[0]
      const entry = groups.get(group) || { group, count: 0, bytes: 0 }
      entry.count++
      entry.bytes += size
      groups.set(group, entry)
    }
    if (emulator.count) groups.set('emulator', emulator)
    return [...groups.values()]
  })
}

export function clearGameCache(groups) {
  return exclusive(async () => {
    const selected = new Set(groups)
    // 仅删除目录实际枚举到的素材，调用方传入的组名永远不参与拼文件路径。
    for (const { name } of await inventory()) {
      if (!selected.has(name.split('_')[0])) continue
      await Filesystem.deleteFile({ directory, path: root + '/' + name })
      urls.delete(name)
    }
    if (selected.has('emulator')) await clearEmulatorCache()
  })
}

export function gameAssetUrl(name) {
  return urls.get(name)
}

async function download(pack) {
  const { sha256, bytes } = pack
  const response = await CapacitorHttp.get({
    url: serverUrl('/files/app/game-assets/' + sha256 + '.bin'),
    headers: { Cookie: '', 'Cache-Control': 'no-store' },
    connectTimeout: 10000,
    readTimeout: 45000,
    disableRedirects: true,
    responseType: 'arraybuffer',
  })
  // 两端原生桥都以 Base64 传二进制，校验依据只来自随壳/签名页面包下发的清单。
  if (response.status !== 200 || typeof response.data !== 'string') throw new Error('game-asset-unavailable')
  const binary = atob(response.data)
  if (binary.length !== bytes) throw new Error('game-asset-length')
  const data = new Uint8Array(bytes)
  for (let i = 0; i < bytes; i++) data[i] = binary.charCodeAt(i)
  const digest = await crypto.subtle.digest('SHA-256', data)
  if (bytesToHex(new Uint8Array(digest)) !== sha256) throw new Error('game-asset-integrity')
  return { data, base64: response.data }
}

async function installPack(pack, local) {
  const { data, base64 } = await download(pack)
  let offset = 0
  for (const [name, size] of pack.files) {
    if (local.get(name)?.size !== size) {
      const path = root + '/' + name
      const encoded = size === data.length ? base64 : bytesToBase64(data.subarray(offset, offset + size))
      const { uri } = await Filesystem.writeFile({ directory, path, data: encoded, recursive: true })
      local.set(name, { size, uri })
    }
    offset += size
  }
}

export function ensureGameAssets(group, progress) {
  return exclusive(async () => {
    const response = await fetch('/game-assets.json', { cache: 'no-store' })
    if (!response.ok) throw new Error('game-assets-missing')
    const packs = (await response.json()).groups[group]
    if (!Array.isArray(packs) || !packs.length) throw new Error('game-assets-missing')
    for (const { sha256, bytes, files } of packs) {
      if (
        !/^[a-f0-9]{64}$/.test(sha256) ||
        !files.length ||
        files.some(([name, size]) => assetName.exec(name)?.[1] !== group || !Number.isSafeInteger(size) || size <= 0) ||
        files.reduce((total, [, size]) => total + size, 0) !== bytes
      )
        throw new Error('game-assets-invalid')
    }
    const local = new Map((await inventory()).map((file) => [file.name, file]))
    const missing = packs.filter(({ files }) => files.some(([name, size]) => local.get(name)?.size !== size))
    const total = missing.reduce((n, pack) => n + pack.bytes, 0)
    let done = 0
    for (const pack of missing) {
      progress?.(done, total)
      await installPack(pack, local)
      done += pack.bytes
    }

    // 同源本地地址可直接用于图片、音效与 WebGL 画布。清理后再次下载，路径仍相同。
    for (const { files } of packs) {
      for (const [name, , usage] of files) {
        const url = Capacitor.convertFileSrc(local.get(name).uri)
        urls.set(name, url)
        if (usage === 'css') {
          document.documentElement.style.setProperty('--game-' + name.split('.')[0], 'url("' + url + '")')
        } else if (group === 'space-cadet') {
          window.ihomyPinballFiles ??= {}
          window.ihomyPinballFiles[usage] = url
        }
      }
    }
  })
}
