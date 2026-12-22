import { h } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { parse } from 'vue/compiler-sfc'
import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { hasArt, yardLayers } from './yardLandmark'
import { landscapes } from './yardLandscape'
import { districts } from './yardMap'

const file = new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url)
const { buildings } = JSON.parse(readFileSync(file, 'utf8'))

describe('场地位图分层', () => {
  it('长卷每个分区都有独立的 WebP 画稿', () => {
    const images = districts.map(({ key }) => landscapes[key])
    for (const src of images) expect(src).toMatch(/\.webp|^data:image\/webp/)
    expect(new Set(images).size).toBe(districts.length)
  })

  it('所有行业和摆件逐级有不同位图组合，图源均为 WebP', () => {
    const seen = new Set()
    for (const { code, max_level: max } of buildings) {
      for (let level = 0; level <= max; level++) {
        const layers = yardLayers(code, level)
        if (!code.startsWith('DECOR_')) expect(hasArt(code), code).toBe(true)
        expect(layers.length).toBeGreaterThan(0)
        for (const layer of layers) expect(layer.style.backgroundImage).toMatch(/\.webp|^url\("data:image\/webp/)
        const key = JSON.stringify(layers)
        expect(seen.has(key), code + ' ' + level).toBe(false)
        seen.add(key)
      }
    }
    expect(seen.size).toBe(buildings.reduce((n, row) => n + row.max_level + 1, 0))
  })
  it('同一建筑的扩建先添置器材，再升级主体', () => {
    const base = (n) => yardLayers('LUMBER_YARD', n)[0].style.backgroundPosition
    expect(base(1)).toBe(base(2))
    expect(new Set([1, 4, 7, 10].map(base)).size).toBe(4)
    expect(yardLayers('constructor', 0)).toEqual([])
    expect(yardLayers('DECOR_NONE', 0)).toEqual([])
  })
})

it('筹备绘图，施工敲锤，等待确认和空闲时停止', async () => {
  // 本仓 Vitest 将 .vue 导入替换为空组件，直接渲染真实模板。
  const source = readFileSync(new URL('./YardActivity.vue', import.meta.url), 'utf8')
  const YardActivity = { props: ['phase'], template: parse(source).descriptor.template.content }
  const render = (phase) => renderToString(h(YardActivity, { phase }))
  expect(await render('planning')).toContain('class="yard-activity planning"')
  expect(await render('constructing')).toContain('class="yard-activity constructing"')
  for (const phase of ['confirming', undefined]) expect(await render(phase)).not.toContain('yard-activity')
})
