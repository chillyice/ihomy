import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { expect, it, onTestFinished, vi } from 'vitest'
import { appGameAssets, checkAppGameAssets } from '../../scripts/app-game-assets.mjs'

it.each([
  ['app', '', false],
  ['app', '1', true],
  ['production', '', true],
])('游戏入口与路由共用打包选择 %s / %s', async (mode, enabled, expected) => {
  vi.stubEnv('MODE', mode)
  vi.stubEnv('VITE_APP_LARGE_GAMES', enabled)
  try {
    vi.resetModules()
    const { GAME_ENTRIES, includeLargeGames } = await import('../utils/games/gameEntries')
    expect(includeLargeGames).toBe(expected)
    expect(GAME_ENTRIES.some((game) => game.path === '/games/homestead')).toBe(expected)
    expect(GAME_ENTRIES.some((game) => game.path === '/games/2048')).toBe(true)
  } finally {
    vi.unstubAllEnvs()
    vi.resetModules()
  }
})

function fixture() {
  const temp = resolve(tmpdir())
  const root = mkdtempSync(join(temp, 'ihomy-app-assets-'))
  onTestFinished(() => {
    if (dirname(root) === temp) rmSync(root, { recursive: true, force: true })
  })
  function put(path, content = path) {
    const file = join(root, path)
    mkdirSync(dirname(file), { recursive: true })
    writeFileSync(file, content)
    return file.replaceAll('\\', '/')
  }
  const dir = join(root, 'dist')
  return { root, dir, put }
}

it.each(['', '1'])('大型游戏开关 %s 控制额外资源包，图集和弹球引擎均不进入壳内', (enabled) => {
  const { root, dir, put } = fixture()
  const plugin = appGameAssets('V1.0')
  const pinball = 'mini-games/space-cadet/'
  const heavy = [pinball + 'SpaceCadetPinball.data', pinball + 'SpaceCadetPinball.wasm', 'ruffle/a.wasm', 'emulatorjs/core.wasm']
  for (const path of heavy) put('public/' + path)
  put('public/' + pinball + 'index.html')
  const atlas = put('src/assets/games/homestead/atlas/spring.webp')
  const icon = put('src/assets/games/icons/tile.svg')
  plugin.configResolved({ root, publicDir: join(root, 'public'), env: { VITE_APP_LARGE_GAMES: enabled } })
  const page = plugin.resolveId('@/views/games/Homestead.vue')
  if (enabled) expect(page).toBeUndefined()
  else expect(page).toMatch(/\/views\/games\/Games\.vue$/)
  expect(plugin.resolveId('@/views/games/Sudoku.vue')).toBeUndefined()
  plugin.buildStart()
  expect(plugin.config().build.copyPublicDir).toBe(false)
  expect(plugin.load(icon)).toBeUndefined()
  expect(plugin.load(atlas + '?url')).toContain('gameAssetUrl(')
  const css = plugin.transform('a{background:url(@/assets/games/homestead/atlas/spring.webp)}', join(root, 'style.css'))
  expect(css.code).toContain('var(--game-homestead_')
  plugin.writeBundle({ dir }, {})
  expect(existsSync(join(dir, pinball, 'index.html'))).toBe(true)
  for (const path of heavy) {
    expect(existsSync(join(dir, path))).toBe(false)
    expect(existsSync(join(root, 'public', path))).toBe(true)
  }
  const { groups } = JSON.parse(readFileSync(join(dir, 'game-assets.json'), 'utf8'))
  if (!enabled) {
    expect(groups.homestead).toBeUndefined()
    expect(() => checkAppGameAssets(dir, 'android')).not.toThrow()
    return
  }
  expect(groups.homestead).toHaveLength(1)
  const [pack] = groups.homestead
  expect(pack.files[0][2]).toBe('css')
  expect(readFileSync(join(root, 'dist-game-assets', pack.sha256 + '.bin'))).toEqual(readFileSync(atlas))
  for (const platform of ['android', 'ios']) expect(() => checkAppGameAssets(dir, platform)).not.toThrow()
})

it('素材绕过外置流程时构建失败，防止把原图装进壳里', () => {
  const { dir } = fixture()
  const tile = { type: 'asset', originalFileNames: ['src/assets/games/homestead/atlas/spring.webp'] }
  expect(() => appGameAssets('V1.0').writeBundle({ dir }, { tile })).toThrow('spring.webp')
})

it('阻止同步普通网页和混入模拟器的产物，保留独立的 iOS 商店构建', () => {
  const { dir, put } = fixture()
  put('dist/index.html')
  expect(() => checkAppGameAssets(dir, 'android')).toThrow('app:build')
  put('dist/ios-store.json', '{"channel":"ios-store"}')
  expect(() => checkAppGameAssets(dir, 'ios')).not.toThrow()
  expect(() => checkAppGameAssets(dir, 'android')).toThrow('app:build')
  put('dist/emulatorjs/core.wasm')
  expect(() => checkAppGameAssets(dir, 'ios')).toThrow('emulatorjs')
  put('dist/sw.js')
  expect(() => checkAppGameAssets(dir, 'android')).toThrow('sw.js')
})
