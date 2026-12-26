// 让 Web 的主题变量直接约束两个独立客户端，不再手抄一份期望值。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

const read = (file) => readFileSync(resolve(process.cwd(), file), 'utf8')
const sheet = read('src/styles/main.css')
const swift = read('ios-native/Ihomy/Core/Theme/ThemeStore.swift')
const kotlin = read('android-native/app/src/main/java/top/ihomy/app/native/core/theme/ThemePalette.kt')
const fields = [
  ['bg', 'background', 'bg'],
  ['bg-2', 'backgroundSecondary', 'bg2'],
  ['card', 'card', 'card'],
  ['card-2', 'cardSecondary', 'card2'],
  ['text', 'text', 'text'],
  ['text-secondary', 'textSecondary', 'text2'],
  ['text-tertiary', 'textTertiary', 'text3'],
  ['accent', 'accent', 'accent'],
  ['brand', 'brand', 'brand'],
  ['brand-text', 'brandText', 'brandText'],
  ['danger', 'danger', 'danger'],
  ['warning', 'warning', 'warning'],
  ['green', 'green', 'green'],
]

function variables(selector) {
  const block =
    ('\n' + sheet)
      .split('\n' + selector + ' {')
      .slice(1)
      .map((part) => part.split('}')[0])
      .find((part) => part.includes('--color-bg:')) || ''
  return Object.fromEntries([...block.matchAll(/--([\w-]+):\s*#([\da-f]{6});/gi)].map(([, key, hex]) => [key, hex.toUpperCase()]))
}

describe('Web 与原生调色板', () => {
  for (const theme of ['warm', 'guangchen', 'liquid']) {
    for (const mode of ['Dawn', 'Dusk']) {
      const name = theme + mode
      it(name, () => {
        const dark = mode === 'Dusk'
        const css = { ...variables(':root'), ...(dark && variables('html.dark')) }
        if (theme !== 'guangchen') {
          const base = 'html.theme-' + theme
          Object.assign(css, variables(base), dark && variables(base + '.dark'))
        }
        const apple = swift.split('let ' + name + ' = ThemePalette(')[1]?.split('\n    )')[0]
        const android = kotlin.split('val ' + name + ' = Palette(')[1]?.split('\n    )')[0]
        for (const [key, ios, kt] of fields) {
          const hex = css['color-' + key]
          expect(hex, name + ' ' + key).toBeDefined()
          expect.soft(apple?.includes(ios + ': Color(hex: 0x' + hex + ')'), name + ' iOS ' + key + ' ' + hex).toBe(true)
          expect.soft(android?.includes(kt + ' = Color(0xFF' + hex + ')'), name + ' Android ' + key + ' ' + hex).toBe(true)
        }
      })
    }
  }
})
