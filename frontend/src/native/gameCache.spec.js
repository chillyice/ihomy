import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createHash } from 'node:crypto'
import { CapacitorHttp } from '@capacitor/core'
import { Filesystem } from '@capacitor/filesystem'
import { clearEmulatorCache, emulatorCacheUsage } from './emulatorCache'
import { clearGameCache, ensureGameAssets, gameAssetUrl, listGameCache } from './gameCache'
import { makeGamePacks } from '../../scripts/app-game-assets.mjs'

vi.mock('@capacitor/core', () => ({
  CapacitorHttp: { get: vi.fn() },
  Capacitor: { convertFileSrc: (uri) => uri.replace('file://', 'https://localhost/_capacitor_file_') },
}))
vi.mock('@capacitor/filesystem', () => ({
  Directory: { Cache: 'CACHE' },
  Filesystem: { readdir: vi.fn(), writeFile: vi.fn(), deleteFile: vi.fn() },
}))
vi.mock('./emulatorCache', () => ({ emulatorCacheUsage: vi.fn(), clearEmulatorCache: vi.fn() }))
vi.mock('@/utils/assetUrl', () => ({ serverUrl: (path) => 'https://ihomy.test' + path }))

const store = new Map()
const packs = new Map()
const files = new Map()
function asset(group, content, usage) {
  const data = Buffer.from(content)
  const name = group + '_' + createHash('sha256').update(data).digest('hex').slice(0, 24) + '.webp'
  files.set(name, { group, key: `games/${group}/${content}.webp`, name, data, usage })
  return name
}
const cover = asset('homestead', 'image', 'css')
const tile = asset('homestead', 'tile')
const card = asset('poker', 'card')
const engine = asset('space-cadet', 'engine', 'SpaceCadetPinball.wasm')
const groups = makeGamePacks(files, (digest, buffer) => packs.set(digest, buffer))
const root = 'ihomy-game-assets/'
const setProperty = vi.fn()

beforeEach(() => {
  vi.clearAllMocks()
  store.clear()
  vi.stubGlobal('document', { documentElement: { style: { setProperty } } })
  vi.stubGlobal('window', {})
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => ({ ok: true, json: async () => ({ groups }) })),
  )
  emulatorCacheUsage.mockResolvedValue({ group: 'emulator', count: 0, bytes: 0 })
  Filesystem.readdir.mockImplementation(async ({ directory, path }) => {
    expect([directory, path]).toEqual(['CACHE', root.slice(0, -1)])
    return {
      files: [...store].map(([name, data]) => ({ name, size: data.length, type: 'file', uri: 'file:///cache/' + name })),
    }
  })
  Filesystem.writeFile.mockImplementation(async ({ path, data, directory }) => {
    expect(directory).toBe('CACHE')
    const name = path.slice(root.length)
    store.set(name, Buffer.from(data, 'base64'))
    return { uri: 'file:///cache/' + name }
  })
  Filesystem.deleteFile.mockImplementation(async ({ path }) => store.delete(path.slice(root.length)))
  CapacitorHttp.get.mockImplementation(async ({ url }) => {
    const [, digest] = url.match(/^https:\/\/ihomy\.test\/files\/app\/game-assets\/([0-9a-f]{64})\.bin$/)
    return { status: 200, data: packs.get(digest).toString('base64') }
  })
})

describe('原生游戏素材', () => {
  it('按组下载、还原各文件和 CSS，本机命中和并发进入都不重复下载', async () => {
    const progress = vi.fn()
    await Promise.all([ensureGameAssets('homestead', progress), ensureGameAssets('homestead')])
    expect(progress).toHaveBeenCalledWith(0, 9)
    expect(CapacitorHttp.get).toHaveBeenCalledTimes(groups.homestead.length)
    expect(store.get(cover).toString()).toBe('image')
    expect(store.get(tile).toString()).toBe('tile')
    expect(store.has(card)).toBe(false)
    expect(gameAssetUrl(tile)).toBe('https://localhost/_capacitor_file_/cache/' + tile)
    expect(setProperty).toHaveBeenCalledWith('--game-' + cover.split('.')[0], 'url("' + gameAssetUrl(cover) + '")')
    expect(await listGameCache()).toEqual([{ group: 'homestead', bytes: 9, count: 2 }])
  })

  it('按清单拆包，文件缺损只修补缺失项，弹球的本地路径交给同源子页面', async () => {
    store.set(cover, Buffer.from('image'))
    store.set(tile, Buffer.alloc(0))
    await ensureGameAssets('homestead')
    expect(Filesystem.writeFile).toHaveBeenCalledTimes(1)
    await ensureGameAssets('space-cadet')
    expect(window.ihomyPinballFiles['SpaceCadetPinball.wasm']).toBe(gameAssetUrl(engine))
  })

  it('只删除勾选的缓存，保留存档与其他游戏；再玩同一游戏自动重下', async () => {
    emulatorCacheUsage.mockResolvedValue({ group: 'emulator', bytes: 7, count: 1 })
    await ensureGameAssets('poker')
    await ensureGameAssets('homestead')
    store.set('save.json', Buffer.from('saved'))
    await clearGameCache(['poker', '../', 'save.json'])
    expect(store.has(card)).toBe(false)
    expect(store.has('save.json')).toBe(true)
    expect(await listGameCache()).toEqual([
      { group: 'homestead', count: 2, bytes: 9 },
      { group: 'emulator', count: 1, bytes: 7 },
    ])
    expect(clearEmulatorCache).not.toHaveBeenCalled()
    const downloaded = CapacitorHttp.get.mock.calls.length
    await ensureGameAssets('poker')
    expect(CapacitorHttp.get).toHaveBeenCalledTimes(downloaded + groups.poker.length)
    await clearGameCache(['emulator', 'poker', 'homestead'])
    expect(clearEmulatorCache).toHaveBeenCalledOnce()
    expect([...store.keys()]).toEqual(['save.json'])
  })

  it.each([{ status: 404 }, { status: 200, data: btoa('truncated') }, { status: 200, data: btoa('fake') }])(
    '拒绝下载错误、截断和同大小坏包，允许重试 %#',
    async (response) => {
      CapacitorHttp.get.mockResolvedValueOnce(response)
      await expect(ensureGameAssets('poker')).rejects.toThrow()
      expect(Filesystem.writeFile).not.toHaveBeenCalled()
      await ensureGameAssets('poker')
      expect(store.get(card).toString()).toBe('card')
    },
  )

  it('首次打开无目录按空处理，不吞掉权限错误', async () => {
    Filesystem.readdir.mockRejectedValueOnce({ code: 'OS-PLUG-FILE-0008' })
    expect(await listGameCache()).toEqual([])
    Filesystem.readdir.mockRejectedValueOnce(new Error('permission'))
    await expect(listGameCache()).rejects.toThrow('permission')
  })

  it('拒绝不属于本组的清单路径', async () => {
    fetch.mockResolvedValueOnce({ ok: true, json: async () => ({ groups: { poker: groups.homestead } }) })
    await expect(ensureGameAssets('poker')).rejects.toThrow('game-assets-invalid')
    expect(CapacitorHttp.get).not.toHaveBeenCalled()
  })

  it('升级替换单个素材时只下载它所在的包，已有缓存与其他包保持不动', async () => {
    const make = (entries) => {
      const map = new Map()
      for (const [key, content] of entries) {
        const data = Buffer.from(content)
        const name = 'poker_' + createHash('sha256').update(data).digest('hex').slice(0, 24) + '.webp'
        map.set(name, { group: 'poker', key, name, data })
      }
      return map
    }
    const entries = ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'].map((key) => [`games/poker/${key}.webp`, key])
    const before = make(entries)
    const changedName = [...before.values()].find((file) => file.key === 'games/poker/a.webp').name
    const after = make(entries.map(([key, content]) => [key, key === 'games/poker/a.webp' ? 'replaced' : content]))
    const newName = [...after.values()].find((file) => file.key === 'games/poker/a.webp').name
    const packsBefore = makeGamePacks(before, (digest, buffer) => packs.set(digest, buffer))
    const packsAfter = makeGamePacks(after, (digest, buffer) => packs.set(digest, buffer))
    const unchanged = packsBefore.poker.filter((pack) => packsAfter.poker.some((next) => next.sha256 === pack.sha256))
    expect(unchanged).toHaveLength(packsBefore.poker.length - 1)

    fetch.mockResolvedValueOnce({ ok: true, json: async () => ({ groups: packsBefore }) })
    await ensureGameAssets('poker')
    expect(store.has(changedName)).toBe(true)

    const downloads = CapacitorHttp.get.mock.calls.length
    const writes = Filesystem.writeFile.mock.calls.length
    fetch.mockResolvedValueOnce({ ok: true, json: async () => ({ groups: packsAfter }) })
    await ensureGameAssets('poker')
    expect(CapacitorHttp.get).toHaveBeenCalledTimes(downloads + 1)
    expect(Filesystem.writeFile).toHaveBeenCalledTimes(writes + 1)
    expect(store.has(changedName)).toBe(true)
    expect(store.has(newName)).toBe(true)
    expect(store.get(newName).toString()).toBe('replaced')
  })
})
