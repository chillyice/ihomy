// Compare the native theme definitions with the actual CSS tokens, including alpha.
// Run from the repository root with node scripts/check-native-colors.mjs.
import { readFileSync } from 'node:fs'

const read = (file) => readFileSync(new URL('../frontend/' + file, import.meta.url), 'utf8')
const css = read('src/styles/main.css').replace(/\/\*[\s\S]*?\*\//g, '')
const android = read('android-native/app/src/main/java/top/ihomy/app/native/core/theme/ThemePalette.kt')
const ios = read('ios-native/Ihomy/Core/Theme/ThemeStore.swift')

function tokens(selector) {
  const block = [...css.matchAll(/^([.:a-z-]+)\s*\{([^}]+)\}/gm)]
    .find(([, head, body]) => head === selector && body.includes('--color-bg:'))
  if (!block) throw new Error('Missing palette ' + selector)
  return Object.fromEntries([...block[2].matchAll(/--([\w-]+):\s*([^;]+);/g)].map(([, key, value]) => [key, value.trim()]))
}

const hex = (n) => Math.round(n).toString(16).padStart(2, '0')
function toARGB(values, raw) {
  const rgb = raw?.match(/^#([0-9a-f]{6})$/i)
  if (rgb) return 'ff' + rgb[1].toLowerCase()
  const ref = raw?.match(/^var\(--([\w-]+)\)$/)
  if (ref) return toARGB(values, values[ref[1]])
  const rgba = raw?.match(/^rgba\(([\d.,\s]+)\)$/)
  if (rgba) {
    const [r, g, b, a] = rgba[1].split(',').map(Number)
    return hex(a * 255) + hex(r) + hex(g) + hex(b)
  }
  const wash = raw?.match(/^color-mix\(in srgb, (var\(--[\w-]+\)) ([\d.]+)%, transparent\)$/)
  if (wash) return hex((Number(wash[2]) / 100) * 255) + toARGB(values, wash[1]).slice(2)
  throw new Error('Unresolved color ' + raw)
}

const names = [
  ['bg', 'background'], ['bg-2', 'backgroundSecondary', 'bg2'],
  ['card'], ['card-2', 'cardSecondary', 'card2'],
  ['text'], ['text-secondary', 'textSecondary', 'text2'], ['text-tertiary', 'textTertiary', 'text3'],
  ['accent'], ['brand'], ['brand-text', 'brandText', 'brandText'],
  ['danger'], ['warning'], ['green'], ['border'], ['line'], ['primary'],
  ['leaf-accent', 'leaf', 'leaf'], ['leaf-ink', 'leafInk', 'leafInk'], ['leaf-wash', 'leafWash', 'leafWash'],
]

function nativeColors(theme, mode) {
  const name = theme + (mode === 'dusk' ? 'Dusk' : 'Dawn')
  const k = android.split('val ' + name + ' = Palette(')[1]?.split('\n    )')[0]
  const s = ios.split('static let ' + name + ' = ThemePalette(')[1]?.split('\n    )')[0]
  if (!k || !s) throw new Error('Missing native palette ' + name)
  const kotlin = Object.fromEntries([...k.matchAll(/(\w+)\s*=\s*Color\(0x([0-9a-f]{8})\)/gi)]
    .map(([, key, value]) => [key, value.toLowerCase()]))
  const swift = Object.fromEntries([...s.matchAll(/(\w+): Color\(hex: 0x([0-9a-f]{6})(?:, opacity: ([.\d]+))?\)/gi)]
    .map(([, key, value, alpha]) => [key, hex(Number(alpha ?? 1) * 255) + value.toLowerCase()]))
  const primary = ios.split('case (.' + theme + ', .' + mode + '): return Color(hex: 0x')[1]?.slice(0, 6)
  if (primary) swift.primary = 'ff' + primary.toLowerCase()
  return { kotlin, swift }
}

// ThemeSwatch.vue previews read the theme catalog directly. Both native pickers
// use the palette background for the corresponding mode.
const catalog = read('src/theme/index.js')
const previews = Object.fromEntries([...catalog.matchAll(
  /id:\s*'(\w+)',\s*(?:label:\s*\{[^{}]*\},\s*)?meta:\s*\{\s*dawn:\s*'#([a-f0-9]{6})',\s*dusk:\s*'#([a-f0-9]{6})'\s*\}/gi,
)].map(([, id, dawn, dusk]) => [id, { dawn, dusk }]))
const errors = []
let checked = 0
for (const theme of ['warm', 'guangchen', 'liquid']) {
  for (const mode of ['dawn', 'dusk']) {
    const values = tokens(':root')
    if (mode === 'dusk') Object.assign(values, tokens('html.dark'))
    if (theme !== 'guangchen') Object.assign(values, tokens('html.theme-' + theme + (mode === 'dusk' ? '.dark' : '')))
    const { kotlin, swift } = nativeColors(theme, mode)
    const scrim = toARGB(values, values['overlay-scrim'])
    checked++
    if (kotlin.dialogScrim !== scrim) errors.push(['Android', theme, mode, 'overlay-scrim', scrim, kotlin.dialogScrim].join(' '))
    if (!previews[theme]?.[mode]) throw new Error('Missing theme preview ' + theme + '/' + mode)
    const preview = 'ff' + previews[theme][mode].toLowerCase()
    for (const [platform, actual] of [['Android', kotlin.bg], ['iOS', swift.background]]) {
      checked++
      if (preview !== actual) errors.push([platform, theme, mode, 'preview', preview, actual].join(' '))
    }
    for (const [key, swiftKey = key, kotlinKey = key] of names) {
      const field = key.startsWith('leaf-') ? key : 'color-' + key
      const raw = values[field] ?? (key === 'line' ? values['color-border'] : null)
      const expected = toARGB(values, raw)
      for (const [platform, actual] of [['Android', kotlin[kotlinKey]], ['iOS', swift[swiftKey]]]) {
        checked++
        if (expected !== actual) errors.push([platform, theme, mode, field, expected, actual].join(' '))
      }
    }
  }
}

if (errors.length) {
  console.error('Platform, theme, mode, token, Web ARGB, native ARGB\n' + errors.join('\n'))
  process.exitCode = 1
} else {
  console.log(checked + ' native color values match Web (3 themes, light and dark, Android and iOS)')
}
