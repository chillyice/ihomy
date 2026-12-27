// Build a double-clickable, self-contained copy from the same stage as the game library.
// From frontend: node scripts/export-embermoon.mjs <path-to-Embermoon.html>
import { writeFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { resolve } from 'node:path'
import { build } from 'vite'
import vue from '@vitejs/plugin-vue'

const root = fileURLToPath(new URL('../', import.meta.url))
const target = process.argv[2]
if (!target?.endsWith('.html')) throw new Error('Provide an output .html path')
const entry = 'virtual:embermoon'
const result = await build({
  configFile: false,
  root,
  publicDir: false,
  resolve: { alias: { '@': resolve(root, 'src') } },
  plugins: [
    vue(),
    {
      name: 'embermoon-offline',
      resolveId(id) {
        if (id === entry) return '\0' + entry
      },
      load(id) {
        if (id !== '\0' + entry) return
        return `
        import { createApp } from 'vue'
        import { createI18n } from 'vue-i18n'
        import Stage from '@/views/games/embermoon/Stage.vue'
        createApp(Stage, {standalone:true,storageKey:'embermoon:offline:v1'})
          .use(createI18n({legacy:false,locale:'zh-CN'})).mount('#game')
      `
      },
    },
  ],
  build: {
    write: false,
    assetsInlineLimit: () => true,
    cssCodeSplit: false,
    rolldownOptions: { input: entry, output: { format: 'iife' } },
  },
})
const data = result.output
const js = data.find((file) => file.type === 'chunk' && file.isEntry)
const css = data.find((file) => file.type === 'asset' && file.fileName.endsWith('.css'))
if (!js || !css || data.length !== 2) throw new Error('Unexpected game bundle contents')
const html = `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>烬月 · Embermoon</title>
<style>html,body,#game{width:100%;height:100%;margin:0;overflow:hidden;background:#030814}
${css.source}</style></head>
<body><main id="game"></main><script>${js.code.replace(/<\/script/gi, '<\\/script')}</script></body></html>`
await writeFile(target, html, 'utf8')
console.log(`Embermoon · ${Buffer.byteLength(html)} bytes · ${target}`)
