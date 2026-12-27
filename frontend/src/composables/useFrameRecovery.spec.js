import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, shallowRef } from 'vue'
import { useFrameRecovery } from './useFrameRecovery'

function documentFor({ failed = false, sized = true, audio = true, starting = false } = {}) {
  const status = { hidden: !failed && !starting, textContent: failed ? '载入失败' : '下载中' }
  const canvas = Object.assign(new EventTarget(), { width: 300, height: 150, sized, hasAttribute: () => canvas.sized })
  return Object.assign(new EventTarget(), {
    URL: 'https://example.test/embedded/',
    readyState: 'complete',
    defaultView: { Module: { calledRun: !starting }, AudioContext: audio ? class {} : undefined },
    getElementById: (name) => ({ status, canvas })[name],
  })
}

describe('内嵌页首帧与操作保护', () => {
  let scope, frame, recovery, onReady

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'performance'] })
    scope = effectScope()
    frame = shallowRef(null)
    onReady = vi.fn()
    recovery = scope.run(() => useFrameRecovery(frame, onReady))
  })
  afterEach(() => {
    scope.stop()
    vi.useRealTimers()
  })

  async function mount(doc) {
    frame.value = Object.assign(new EventTarget(), { contentDocument: doc })
    await nextTick()
  }

  it('先出现空白文档、真实文档完成却没有 load，仍只触发一次就绪', async () => {
    await mount({ URL: 'about:blank', readyState: 'complete' })
    await vi.advanceTimersByTimeAsync(500)
    expect(recovery.frameLoaded.value).toBe(false)
    frame.value.contentDocument = documentFor()
    await vi.advanceTimersByTimeAsync(500)
    frame.value.dispatchEvent(new Event('load'))
    expect(onReady).toHaveBeenCalledTimes(1)
    expect(vi.getTimerCount()).toBe(0)
  })

  it('入口已执行但画布还是 HTML 默认大小，超过宽限时间才重建', async () => {
    await mount(documentFor({ sized: false }))
    await vi.advanceTimersByTimeAsync(11999)
    expect(recovery.frameKey.value).toBe(0)
    expect(onReady).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(1501)
    expect(recovery.frameKey.value).toBe(1)
    await mount(documentFor())
    expect(recovery.frameLoaded.value).toBe(true)
  })

  it('明确加载失败最多自动重试两次，手动重试重新计数', async () => {
    for (const delay of [1500, 5500, 60000]) {
      await mount(documentFor({ failed: true }))
      await vi.advanceTimersByTimeAsync(delay)
    }
    expect(recovery.frameKey.value).toBe(2)
    expect(recovery.frameFailed.value).toBe(true)
    recovery.reloadFrame()
    await mount(documentFor({ failed: true }))
    await vi.advanceTimersByTimeAsync(1500)
    expect(recovery.frameKey.value).toBe(4)
  })

  it('缺少 Web Audio 时只提供能力提示，不会循环重建', async () => {
    await mount(documentFor({ sized: false, audio: false }))
    await vi.advanceTimersByTimeAsync(90000)
    expect(recovery.needsAudio.value).toBe(true)
    expect(recovery.frameKey.value).toBe(0)
  })

  it('默认超时后保留仍在前进的下载，接受迟到的就绪通知', async () => {
    const doc = documentFor({ starting: true })
    await mount(doc)
    await vi.advanceTimersByTimeAsync(30000)
    doc.getElementById('status').textContent = '正在准备'
    await vi.advanceTimersByTimeAsync(15000)
    expect(recovery.frameFailed.value).toBe(true)
    doc.defaultView.Module.calledRun = true
    doc.getElementById('status').hidden = true
    await vi.advanceTimersByTimeAsync(1000)
    expect(recovery.frameFailed.value).toBe(false)
    expect(recovery.frameLoaded.value).toBe(true)
    expect(recovery.frameKey.value).toBe(0)
  })

  it('同一次启动长时间没有进度，只为超时补一次自动重试', async () => {
    for (let i = 0; i < 2; i++) {
      await mount(documentFor({ starting: true }))
      await vi.advanceTimersByTimeAsync(46500)
    }
    expect(recovery.frameFailed.value).toBe(true)
    expect(recovery.frameKey.value).toBe(1)
  })

  it('退避过程中开始操作，保留原实例', async () => {
    const doc = documentFor()
    await mount(doc)
    doc.getElementById('canvas').dispatchEvent(new Event('webglcontextlost'))
    recovery.markUsed()
    await vi.advanceTimersByTimeAsync(2000)
    expect(recovery.frameFailed.value).toBe(true)
    expect(recovery.frameKey.value).toBe(0)
  })

  it('旧文档和离开页面后的超时任务不得重建新实例', async () => {
    const old = documentFor()
    await mount(old)
    await mount(documentFor({ sized: false }))
    old.getElementById('canvas').dispatchEvent(new Event('webglcontextlost'))
    await vi.advanceTimersByTimeAsync(2000)
    expect(recovery.frameKey.value).toBe(0)
    scope.stop()
    expect(vi.getTimerCount()).toBe(0)
    await vi.advanceTimersByTimeAsync(50000)
    expect(recovery.frameKey.value).toBe(0)
  })
})
