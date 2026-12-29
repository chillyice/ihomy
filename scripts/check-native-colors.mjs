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
// Web's window and iOS's system-backed liquid are deliberately platform-specific.
// Require a fresh audit if any platform adds another palette.
const shared = ['warm', 'guangchen']
const inventory = (actual, expected, platform) => {
  if ([...actual].sort().join(',') !== [...expected].sort().join(',')) {
    throw new Error(platform + ' palette inventory changed: ' + actual.join(', '))
  }
}
inventory(Object.keys(previews), [...shared, 'window'], 'Web')
inventory([...android.matchAll(/val (\w+)Dawn = Palette\(/g)].map(([, id]) => id), shared, 'Android')
inventory([...ios.matchAll(/static let (\w+) = ThemePalette\(/g)].map(([, id]) => id),
  [...shared.flatMap((id) => [id + 'Dawn', id + 'Dusk']), 'liquid'], 'iOS')
for (const mode of ['dawn', 'dusk']) {
  const values = tokens('html.theme-window' + (mode === 'dusk' ? '.dark' : ''))
  if (toARGB(values, values['color-bg']) !== 'ff' + previews.window[mode].toLowerCase()) {
    errors.push('Web window preview ' + mode)
  }
}
const liquid = ios.split('static let liquid = ThemePalette(')[1]?.split('\n    )')[0]
const systemColors = {
  background: 'systemGroupedBackground', backgroundSecondary: 'secondarySystemGroupedBackground',
  card: 'secondarySystemGroupedBackground', cardSecondary: 'tertiarySystemGroupedBackground',
  text: 'label', textSecondary: 'secondaryLabel', textTertiary: 'secondaryLabel',
  brand: 'systemBlue', danger: 'systemRed', warning: 'systemOrange', green: 'systemGreen',
  border: 'separator', leaf: 'systemBlue', leafInk: 'systemBlue', line: 'systemFill', accent: 'systemTeal',
}
for (const [field, color] of Object.entries(systemColors)) {
  if (!liquid?.includes(field + ': Color(uiColor: .' + color + '),')) errors.push('iOS liquid ' + field)
}
for (const token of ['brandText: .white,', 'leafWash: Color(uiColor: .systemBlue).opacity(0.12),', 'isLiquid: true']) {
  if (!liquid?.includes(token)) errors.push('iOS liquid ' + token)
}
if (!ios.includes('self == .liquid ? .warm : self') || !ios.includes('case (.liquid, _): return palette.text')) {
  errors.push('iOS liquid Web fallback or primary color')
}

for (const theme of shared) {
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
  console.log(checked + ' shared color checks passed (warm and guangchen, light and dark). Web window previews and iOS liquid system colors verified.')
}
