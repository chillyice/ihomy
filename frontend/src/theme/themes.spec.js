import { afterEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { useThemeStore } from '@/stores/theme'
import { applyTheme, loadTheme, SELECTABLE_THEME_IDS, THEMES, THEME_STORAGE_KEY } from './index'

function stubStorage(raw) {
  const map = new Map()
  if (raw != null) map.set(THEME_STORAGE_KEY, raw)
  vi.stubGlobal('localStorage', {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
  })
}

afterEach(() => vi.unstubAllGlobals())

it('光影预览跨越日落和日出时直接切换主题', () => {
  stubStorage()
  const classList = { add: vi.fn(), remove: vi.fn(), toggle: vi.fn() }
  const createElement = vi.fn()
  vi.stubGlobal('document', { documentElement: { classList }, querySelector: () => null, createElement })
  const theme = useThemeStore(createPinia())
  theme.setPreference({ theme: 'warm', mode: 'dawn', autoMode: true }, { sweep: false })
  theme.applyAuto(true, { sweep: false })
  expect(classList.toggle).toHaveBeenLastCalledWith('dark', true)
  theme.applyAuto(false, { sweep: false })
  expect(classList.toggle).toHaveBeenLastCalledWith('dark', false)
  expect(createElement).not.toHaveBeenCalled()
})

describe('主题可选集', () => {
  it('只列暖居/光尘,窗边条目仍留给遗留样式', () => {
    expect(SELECTABLE_THEME_IDS).toEqual(['warm', 'guangchen'])
    expect(THEMES.window).toBeTruthy()
    expect(THEMES.liquid).toBeUndefined()
  })

  it.each(['window', 'liquid'])('旧偏好里的 %s 在加载时回落暖居,晨暮与自动开关保留', (theme) => {
    stubStorage(JSON.stringify({ theme, mode: 'dusk', autoMode: false }))
    expect(loadTheme()).toMatchObject({ theme: 'warm', mode: 'dusk', autoMode: false })
  })

  it('可选主题照常读回', () => {
    stubStorage(JSON.stringify({ theme: 'guangchen', mode: 'dawn', autoMode: true }))
    expect(loadTheme().theme).toBe('guangchen')
  })

  it('外部传入旧玻璃主题也不能激活或写回该主题', () => {
    stubStorage()
    const classList = { add: vi.fn(), remove: vi.fn(), toggle: vi.fn() }
    const meta = { setAttribute: vi.fn() }
    vi.stubGlobal('document', { documentElement: { classList }, querySelector: () => meta })
    applyTheme({ theme: 'liquid', mode: 'dusk', autoMode: true }, { sweep: false })
    expect(classList.add).toHaveBeenCalledWith('theme-warm')
    expect(meta.setAttribute).toHaveBeenCalledWith('content', THEMES.warm.meta.dusk)
    expect(JSON.parse(localStorage.getItem(THEME_STORAGE_KEY))).toEqual({ theme: 'warm', mode: 'dusk', autoMode: true })
    const store = useThemeStore(createPinia())
    store.setTheme('guangchen')
    store.setTheme('liquid')
    expect(store.theme).toBe('guangchen')
  })
})
