// 富文本渲染的唯一入口:Markdown 源码 → 可安全交给 v-html 的 HTML。
// 用户/管理员可写的内容要渲染成 HTML(目前博客正文、工具箱 Markdown 阅读器、助手回复)一律走这里 ——
// markdown-it 默认开启 html 透传,渲染结果不经消毒直接绑 v-html 会执行注入脚本(见 docs/踩坑速查.md §3.24)。
// 排版基线是 github-markdown-css(样式见 styles/markdown.css),代码块高亮按需懒加载 highlight.js。
import MarkdownIt from 'markdown-it'
import DOMPurify from 'dompurify'
import '@/styles/markdown.css'

const md = new MarkdownIt({
  html: true,
  linkify: true,
  breaks: false,
  typographer: false,
})

// 标题 inline 的纯文本(用于生成目录锚点 id)
function inlineText(token) {
  if (!token || !Array.isArray(token.children)) return token?.content || ''
  return token.children
    .map((child) => {
      if (child.type === 'text' || child.type === 'code_inline') return child.content || ''
      if (child.type === 'image') return child.content || ''
      return ''
    })
    .join('')
}

// 与原实现同口径:去掉标点与空白后转小写,h- 前缀;重复标题追加序号避免锚点撞车
function headingId(rawText, env) {
  const base =
    'h-' +
    String(rawText)
      .replace(/[^\w\u4e00-\u9fa5]+/g, '-')
      .replace(/^-|-$/g, '')
      .toLowerCase()
      .slice(0, 50)
  const seen = env.__mdHeadingIds || (env.__mdHeadingIds = new Map())
  const count = seen.get(base) || 0
  seen.set(base, count + 1)
  return count ? `${base}-${count}` : base
}

// h1 降级为 h2(避免与页面标题的 h1 重复),最高只到 h4,并给每个标题加 id 供目录跳转。
md.renderer.rules.heading_open = (tokens, idx, options, env, self) => {
  const token = tokens[idx]
  const depth = Number(token.tag.slice(1))
  const level = Math.min(depth + (depth === 1 ? 1 : 0), 4)
  token.tag = `h${level}`
  // 对应的 heading_close 在 idx+2,一并改写,由默认 close 规则输出闭合标签
  if (tokens[idx + 2]) tokens[idx + 2].tag = token.tag
  token.attrSet('id', headingId(inlineText(tokens[idx + 1]), env))
  return self.renderToken(tokens, idx, options)
}

// DOMPurify 默认配置足够:<script>、on* 事件属性、javascript: 协议均被剥离;
// 正文用到的表格/代码块/图片与标题 id(目录锚点依赖)、fence 的 language-* class 都在默认白名单内。
export function renderMarkdown(src, sanitizeOptions) {
  if (!src) return ''
  return DOMPurify.sanitize(md.render(String(src), {}), sanitizeOptions)
}

// 行内富文本(日程内容等单行片段):不包 <p>,与 renderMarkdown 共用同一套消毒口径
export function renderInlineMarkdown(src, sanitizeOptions) {
  if (!src) return ''
  return DOMPurify.sanitize(md.renderInline(String(src)), sanitizeOptions)
}

// —— 代码高亮:按语言动态加载 highlight.js,页面没有代码块就不加载任何高亮代码 ——
// 常用语言映射到 highlight.js 模块名;没列出的语言退回纯文本展示,不阻塞正文。
const LANGUAGE_LOADERS = {
  bash: () => import('highlight.js/lib/languages/bash'),
  css: () => import('highlight.js/lib/languages/css'),
  diff: () => import('highlight.js/lib/languages/diff'),
  dockerfile: () => import('highlight.js/lib/languages/dockerfile'),
  go: () => import('highlight.js/lib/languages/go'),
  ini: () => import('highlight.js/lib/languages/ini'),
  java: () => import('highlight.js/lib/languages/java'),
  javascript: () => import('highlight.js/lib/languages/javascript'),
  json: () => import('highlight.js/lib/languages/json'),
  kotlin: () => import('highlight.js/lib/languages/kotlin'),
  less: () => import('highlight.js/lib/languages/less'),
  markdown: () => import('highlight.js/lib/languages/markdown'),
  nginx: () => import('highlight.js/lib/languages/nginx'),
  plaintext: () => import('highlight.js/lib/languages/plaintext'),
  python: () => import('highlight.js/lib/languages/python'),
  scss: () => import('highlight.js/lib/languages/scss'),
  sql: () => import('highlight.js/lib/languages/sql'),
  typescript: () => import('highlight.js/lib/languages/typescript'),
  xml: () => import('highlight.js/lib/languages/xml'),
  yaml: () => import('highlight.js/lib/languages/yaml'),
}

const LANGUAGE_ALIASES = {
  js: 'javascript',
  jsx: 'javascript',
  mjs: 'javascript',
  cjs: 'javascript',
  ts: 'typescript',
  tsx: 'typescript',
  html: 'xml',
  htm: 'xml',
  svg: 'xml',
  vue: 'xml',
  sh: 'bash',
  zsh: 'bash',
  shell: 'bash',
  console: 'bash',
  yml: 'yaml',
  md: 'markdown',
  py: 'python',
  docker: 'dockerfile',
  jsonc: 'json',
  toml: 'ini',
  text: 'plaintext',
  txt: 'plaintext',
}

export function normalizeLanguage(raw) {
  const lang = String(raw || '')
    .trim()
    .toLowerCase()
  if (!lang) return ''
  return LANGUAGE_ALIASES[lang] || lang
}

let hljsPromise = null
const languageLoading = new Map()

function loadHighlighter() {
  if (!hljsPromise) hljsPromise = import('highlight.js/lib/core').then((mod) => mod.default)
  return hljsPromise
}

// 注册单个语言;同一语言只加载一次,未知语言返回 false
function ensureLanguage(hljs, lang) {
  const loader = LANGUAGE_LOADERS[lang]
  if (!loader) return Promise.resolve(false)
  if (hljs.getLanguage(lang)) return Promise.resolve(true)
  let task = languageLoading.get(lang)
  if (!task) {
    task = loader()
      .then((mod) => {
        hljs.registerLanguage(lang, mod.default)
        return true
      })
      .catch(() => false)
    languageLoading.set(lang, task)
  }
  return task
}

function codeLanguage(code) {
  const cls = Array.from(code.classList || []).find((name) => name.startsWith('language-'))
  return cls ? normalizeLanguage(cls.slice('language-'.length)) : ''
}

// 给渲染后的 DOM 里带 language-* 的代码块上高亮。
// 调用方在 v-html 更新后的 nextTick 里调用即可;结果原地替换 code 内容,不触发 Vue 重渲染。
export async function highlightMarkdown(root) {
  if (!root || typeof root.querySelectorAll !== 'function') return
  const blocks = Array.from(root.querySelectorAll('pre code'))
  if (!blocks.length) return

  const pending = []
  for (const code of blocks) {
    if (code.dataset?.highlighted) continue
    const lang = codeLanguage(code)
    if (!lang || lang === 'plaintext') continue
    pending.push({ code, lang })
  }
  if (!pending.length) return

  const hljs = await loadHighlighter()
  const languages = Array.from(new Set(pending.map((item) => item.lang)))
  const available = new Map(await Promise.all(languages.map(async (lang) => [lang, await ensureLanguage(hljs, lang)])))

  for (const { code, lang } of pending) {
    if (!available.get(lang)) continue
    try {
      const result = hljs.highlight(code.textContent || '', { language: lang, ignoreIllegals: true })
      const range = code.ownerDocument.createRange()
      range.selectNodeContents(code)
      code.replaceChildren(range.createContextualFragment(result.value))
      code.classList.add('hljs')
      code.dataset.highlighted = '1'
    } catch {
      // 高亮失败保留纯文本,不影响正文阅读
    }
  }
}
