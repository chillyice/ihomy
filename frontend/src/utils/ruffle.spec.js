import { describe, it, expect, vi } from 'vitest'
import { loadRuffle, ruffleLoadOptions } from './ruffle'

it('加载脚本失败或仅配置了 Ruffle 时可手动重试，多个等待者共用一次请求', async () => {
  const requests = []
  const page = { RufflePlayer: { config: {} } }
  vi.stubGlobal('window', page)
  vi.stubGlobal('__APP_VERSION__', 'test')
  vi.stubGlobal('document', {
    createElement: () => ({ remove: vi.fn() }),
    head: { appendChild: (node) => requests.push(node) },
  })
  try {
    const first = loadRuffle()
    expect(loadRuffle()).toBe(first)
    expect(requests).toHaveLength(1)
    requests[0].onerror()
    await expect(first).rejects.toThrow('load failed')
    expect(requests[0].remove).toHaveBeenCalledOnce()
    const missing = loadRuffle()
    requests[1].onload()
    await expect(missing).rejects.toThrow('load failed')
    const retry = loadRuffle()
    page.RufflePlayer.newest = vi.fn()
    requests[2].onload()
    await expect(retry).resolves.toBe(page.RufflePlayer)
    expect(requests).toHaveLength(3)
  } finally {
    vi.unstubAllGlobals()
  }
})

describe('ruffleLoadOptions 渲染后端选择', () => {
  it('桌面/安卓保持 Ruffle 默认后端(wgpu-webgl),不强制参数', () => {
    expect(ruffleLoadOptions('a.swf', false)).toEqual({ url: 'a.swf' })
  })

  it('iOS/iPadOS 改用 canvas 软件渲染,绕开 wgpu 显存溢出', () => {
    expect(ruffleLoadOptions('a.swf', true)).toEqual({ url: 'a.swf', preferredRenderer: 'canvas' })
  })
})
