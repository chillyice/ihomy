import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { copyText } from './clipboard'

// 纯 node 环境跑:用最小 DOM/剪贴板桩验证「API 优先 + execCommand 兜底」的分支,
// 手机内嵌壳(iOS WKWebView / Android WebView)里写剪贴板会被拒,必须能退回兜底。
function fakeTextarea() {
  const el = { style: {}, value: '', removed: false }
  el.setAttribute = () => {}
  el.focus = () => {}
  el.select = () => {}
  el.setSelectionRange = () => {}
  el.remove = () => {
    el.removed = true
  }
  return el
}

let created

// node 24 自带的 navigator 是只读 getter,统一用 defineProperty 覆盖并在用例后还原
const originals = {}
for (const name of ['window', 'navigator', 'document']) {
  originals[name] = Object.getOwnPropertyDescriptor(globalThis, name)
}
const setGlobal = (name, value) => Object.defineProperty(globalThis, name, { value, configurable: true, writable: true })
const restoreGlobal = (name) => {
  if (originals[name]) Object.defineProperty(globalThis, name, originals[name])
  else delete globalThis[name]
}

beforeEach(() => {
  created = []
  setGlobal('window', { isSecureContext: true })
  setGlobal('navigator', { clipboard: { writeText: vi.fn().mockResolvedValue(undefined) } })
  setGlobal('document', {
    createElement: () => {
      const el = fakeTextarea()
      created.push(el)
      return el
    },
    body: { appendChild: () => {} },
    execCommand: vi.fn(() => true),
  })
})

afterEach(() => {
  restoreGlobal('window')
  restoreGlobal('navigator')
  restoreGlobal('document')
  vi.restoreAllMocks()
})

describe('copyText', () => {
  it('空文本直接返回 false', async () => {
    expect(await copyText('')).toBe(false)
    expect(navigator.clipboard.writeText).not.toHaveBeenCalled()
  })

  it('剪贴板 API 可用时直接写入', async () => {
    expect(await copyText('hello')).toBe(true)
    expect(navigator.clipboard.writeText).toHaveBeenCalledWith('hello')
    expect(created).toHaveLength(0)
  })

  it('剪贴板 API 被拒时退回 execCommand,并清掉临时节点', async () => {
    navigator.clipboard.writeText.mockRejectedValue(new Error('Write permission denied.'))
    expect(await copyText('secret')).toBe(true)
    expect(document.execCommand).toHaveBeenCalledWith('copy')
    expect(created).toHaveLength(1)
    expect(created[0].value).toBe('secret')
    expect(created[0].removed).toBe(true)
  })

  it('API 被拒且 execCommand 返回 false 时返回 false', async () => {
    navigator.clipboard.writeText.mockRejectedValue(new Error('blocked'))
    document.execCommand.mockReturnValue(false)
    expect(await copyText('secret')).toBe(false)
    expect(created[0].removed).toBe(true)
  })

  it('execCommand 抛异常时不外抛,返回 false', async () => {
    navigator.clipboard.writeText.mockRejectedValue(new Error('blocked'))
    document.execCommand.mockImplementation(() => {
      throw new Error('not supported')
    })
    expect(await copyText('secret')).toBe(false)
  })

  it('非安全上下文跳过 API 直接走兜底', async () => {
    globalThis.window.isSecureContext = false
    expect(await copyText('plain')).toBe(true)
    expect(navigator.clipboard.writeText).not.toHaveBeenCalled()
    expect(document.execCommand).toHaveBeenCalledWith('copy')
  })
})
