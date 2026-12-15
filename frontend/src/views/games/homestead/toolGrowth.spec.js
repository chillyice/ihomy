import { readFileSync } from 'node:fs'
import { createSSRApp, h, ref } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { expect, it } from 'vitest'
import ToolArt, { isTieredTool } from './ToolArt'
import { provideToolGrowth, useToolGrowth } from './toolGrowth'

const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const { tools } = JSON.parse(readFileSync(new URL('tools.json', dir), 'utf8'))
// 服务端 HomesteadStarRoutes 从换物秤、淬火钳的阶表派生这两件。
const added = { T_STARGAZING: 'T_CONVERT', T_GEMCUTTING: 'T_ENHANCE' }
const catalog = [...tools, ...Object.entries(added).map(([code, base]) => ({ code, steps: tools.find((t) => t.code === base).steps }))]

it('gives each tool and tier distinct parts, even without color or tier metadata', async () => {
  const seen = new Map()
  for (const { code, steps } of catalog) {
    expect(isTieredTool(code)).toBe(true)
    for (let tier = 0; tier <= steps.length; tier++) {
      const html = await renderToString(h(ToolArt, { code, tier }))
      const geometry = html.match(/ (?:d|cx|cy|rx|ry|transform)="[^"]*"/g)?.join(' ')
      expect(geometry).toBeTruthy()
      expect.soft(seen.get(geometry), code + ' T' + tier).toBeUndefined()
      seen.set(geometry, code + ' T' + tier)
    }
  }
})

it('reads the current tool and honors an explicit tier, including an unowned preview', async () => {
  const { code } = tools[0]
  const toolsWithTier = ref([{ code, tier: 5 }])
  const Icon = {
    props: { code: String, tier: Number },
    setup(props) {
      const current = useToolGrowth(props)
      return () => h(ToolArt, { code: current.tool.value.code, tier: current.tier.value })
    },
  }
  const app = createSSRApp({
    setup() {
      provideToolGrowth(toolsWithTier, ref({ tools }))
      return () => h('div', [h(Icon, { code }), h(Icon, { code, tier: 0 }), h(Icon, { code, tier: 9 })])
    },
  })
  const html = await renderToString(app)
  expect(html.match(/data-tier="[0-9]"/g)).toEqual(['data-tier="5"', 'data-tier="0"', 'data-tier="9"'])
  expect(toolsWithTier.value[0].tier).toBe(5)
  const ids = html.match(/ id="tool-[^"]+"/g)
  expect(new Set(ids).size).toBe(ids.length)
  expect(isTieredTool('OFF_GATHER')).toBe(false)
})
