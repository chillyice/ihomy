// Read the actual settings glyphs, including nested transforms, from the Vue component.
// Run from any directory. Pass --check to detect changes without writing files.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'

const vue = readFileSync(new URL('../src/views/settings/SettingsIcon.vue', import.meta.url), 'utf8').replaceAll('\r', '')
const screen = readFileSync(new URL('Ihomy/Features/Settings/SettingsView.swift', import.meta.url), 'utf8')
const output = new URL('Ihomy/Resources/Assets.xcassets/SettingsSymbols.imageset/', import.meta.url)
const check = process.argv.includes('--check')
const cases = screen.split('enum SettingsPanelID:')[1].split('var id:')[0]
const panels = Array.from(cases.matchAll(/^\s*case (\w+)\s*$/gm), (match) => match[1])
if (panels.length !== 14 || new Set(panels).size !== panels.length) throw Error('Review the settings sheet grid')
const groups = Array.from(vue.matchAll(/<g v-(?:else-)?if="name === '(\w+)'"/g))
const fragments = new Map(
  groups.map((match, index) => {
    const end = groups[index + 1]?.index ?? vue.indexOf('</svg>')
    return [match[1], '<g' + vue.slice(match.index + match[0].length, end).trimEnd()]
  }),
)

function sheet(isDark) {
  const rules = vue.split(isDark ? 'html.dark .settings-icon {' : '.settings-icon {')[1].split('}')[0]
  const colors = new Map(Array.from(rules.matchAll(/(--icon-[\w-]+):\s*(#[\da-f]{6});/gi), (match) => [match[1], match[2]]))
  if (colors.size !== 5) throw Error('Unexpected settings colors')
  const rows = panels.map((name, i) => {
    const group = fragments.get(name)
    if (!group || !group.endsWith('</g>') || /\sv-[a-z]|<script|href=|url\(/i.test(group)) throw Error('Invalid settings glyph ' + name)
    const x = (i % 4) * 32
    const y = Math.floor(i / 4) * 32
    return '  <g transform="translate(' + x + ' ' + y + ')">' + group + '</g>'
  })
  const head = vue
    .slice(vue.indexOf('<svg'), vue.indexOf('>', vue.indexOf('<svg')) + 1)
    .replace(/class="settings-icon"/, 'xmlns="http://www.w3.org/2000/svg" width="128" height="128"')
    .replace('viewBox="0 0 32 32"', 'viewBox="0 0 128 128"')
    .replace(/\s+(aria-hidden|focusable)=".*?"/g, '')
    .replace(/\s+/g, ' ')
    .replace(' >', '>')
  const svg = [head, ...rows, '</svg>', ''].join('\n').replace(/var\((--icon-[\w-]+)\)/g, (_, key) => {
    if (!colors.has(key)) throw Error('Unknown color ' + key)
    return colors.get(key)
  })
  if (!svg.includes('viewBox="0 0 128 128"') || /var\(|undefined/.test(svg)) throw Error('Unexpected SVG')
  return svg
}
if (!check) mkdirSync(output, { recursive: true })
for (const mode of ['dawn', 'dusk']) {
  const path = new URL(mode + '.svg', output)
  const expected = sheet(mode === 'dusk')
  if (check) {
    if (readFileSync(path, 'utf8').replaceAll('\r', '') !== expected) throw Error('Run node frontend/ios-native/settings-icons.mjs')
  } else writeFileSync(path, expected, 'utf8')
}
console.log(panels.length + ' iOS settings icons × 2 modes verified')
