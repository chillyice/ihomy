import { describe, it, expect, vi } from 'vitest'

// 单测跑在 Node 环境,没有 window 时 DOMPurify 不可用;这里只验证 markdown-it 的结构输出,
// 消毒仍由真实的 DOMPurify 默认白名单保证(入口唯一性由 htmlSink.spec.js 守门)。
vi.mock('dompurify', () => ({ default: { sanitize: (html) => html } }))

import { renderMarkdown, renderInlineMarkdown, normalizeLanguage, highlightMarkdown } from './markdown'

describe('markdown 渲染入口', () => {
  it('标题降级:h1→h2、最高到 h4,并生成锚点 id', () => {
    const html = renderMarkdown('# 一级\n\n## 二级\n\n### 三级\n\n##### 五级')
    expect(html).toContain('<h2 id="h-一级">一级</h2>')
    expect(html).toContain('<h2 id="h-二级">二级</h2>')
    expect(html).toContain('<h3 id="h-三级">三级</h3>')
    expect(html).toContain('<h4 id="h-五级">五级</h4>')
    expect(html).not.toContain('<h5')
  })

  it('标题里的行内标记照常渲染,id 取纯文本;重复标题追加序号', () => {
    const html = renderMarkdown('## **Hello** World\n\n## Hello World')
    expect(html).toContain('<h2 id="h-hello-world"><strong>Hello</strong> World</h2>')
    expect(html).toContain('<h2 id="h-hello-world-1">Hello World</h2>')
  })

  it('围栏代码块带上 language-* class 且内容转义', () => {
    const html = renderMarkdown('```js\nconst x = "<b>"\n```')
    expect(html).toContain('class="language-js"')
    expect(html).toContain('&lt;b&gt;')
    expect(html).not.toContain('<b>')
  })

  it('支持表格与链接', () => {
    const html = renderMarkdown('| a | b |\n| - | - |\n| 1 | 2 |\n\n[链接](https://example.com)')
    expect(html).toContain('<table>')
    expect(html).toContain('<a href="https://example.com">链接</a>')
  })

  it('行内渲染不包段落标签', () => {
    expect(renderInlineMarkdown('**加粗** 与 `code`')).toBe('<strong>加粗</strong> 与 <code>code</code>')
  })

  it('输入为空时返回空字符串', () => {
    expect(renderMarkdown('')).toBe('')
    expect(renderInlineMarkdown('')).toBe('')
  })
})

describe('highlightMarkdown', () => {
  function fakeCode(language) {
    const classes = language ? [`language-${language}`] : []
    const code = {
      dataset: {},
      textContent: 'const answer = 42',
      classList: {
        [Symbol.iterator]: () => classes[Symbol.iterator](),
        contains: (name) => classes.includes(name),
        add: (name) => {
          if (!classes.includes(name)) classes.push(name)
        },
      },
      replaced: null,
      replaceChildren(fragment) {
        this.replaced = fragment
      },
    }
    code.ownerDocument = {
      createRange: () => ({
        selectNodeContents() {},
        createContextualFragment: () => ({ fragment: true }),
      }),
    }
    return code
  }

  it('按 language-* 动态加载对应语言并写入高亮结果', async () => {
    const code = fakeCode('js')
    const root = { querySelectorAll: () => [code] }
    await highlightMarkdown(root)
    expect(code.replaced).toEqual({ fragment: true })
    expect(code.classList.contains('hljs')).toBe(true)
    expect(code.dataset.highlighted).toBe('1')
  })

  it('没有围栏语言或未知语言时跳过高亮', async () => {
    const plain = fakeCode('')
    const unknown = fakeCode('made-up-lang')
    await highlightMarkdown({ querySelectorAll: () => [plain, unknown] })
    expect(plain.replaced).toBeNull()
    expect(unknown.replaced).toBeNull()
    expect(unknown.dataset.highlighted).toBeUndefined()
  })

  it('root 为空时安全返回', async () => {
    await expect(highlightMarkdown(null)).resolves.toBeUndefined()
  })
})

describe('normalizeLanguage', () => {
  it('把常见别名归一到 highlight.js 语言名', () => {
    expect(normalizeLanguage('JS')).toBe('javascript')
    expect(normalizeLanguage('tsx')).toBe('typescript')
    expect(normalizeLanguage('vue')).toBe('xml')
    expect(normalizeLanguage('yml')).toBe('yaml')
    expect(normalizeLanguage('shell')).toBe('bash')
    expect(normalizeLanguage('')).toBe('')
  })
})
