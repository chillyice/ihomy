import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { describe, expect, it, vi } from 'vitest'
import { canRecordCanvas, handleOptionalWakeLock, prepareEmulatorRuntime } from '../../../scripts/emulator-runtime.mjs'

describe('离线播放器的可选系统能力', () => {
  it('使用实际安装的加载器，仅在显式调试时检查外部版本', () => {
    const source = readFileSync(new URL('../../../node_modules/@emulatorjs/emulatorjs/data/src/emulator.js', import.meta.url), 'utf8')
    const result = prepareEmulatorRuntime(source)
    expect(result).toContain('if (this.debug) this.checkForUpdates();')
    expect(result).not.toContain('includes(location.hostname))) this.checkForUpdates()')
    expect(result).toContain('RPE.sentinelPromise.catch')
    const window = {}
    runInNewContext(result, { window })
    const runtime = window.EmulatorJS.prototype
    expect(runtime.canRecordCanvas()).toBe(false)
    const createPopup = vi.fn()
    for (const currentCtx of [null, { sources: [] }, { sources: [{ gain: { context: { state: 'running' } } }] }]) {
      runtime.checkStarted.call({ Module: { AL: { currentCtx } }, createPopup })
    }
    expect(createPopup).not.toHaveBeenCalled()
    expect(result).toContain('if (!this.canRecordCanvas() || this.config.buttonOpts.screenRecord.visible === false)')
    expect(result).toMatch(/if \(this.canRecordCanvas\(\)\) \{\s+const screenRecordFPS/)
    expect(result).toMatch(/screenCaptureOptions, true\);\s+\}\s+checkForEmptyMenu\(screenCaptureOptions\)/)
    expect(() => prepareEmulatorRuntime('unknown')).toThrow('入口已变更')
  })

  it('画布可用但录制能力不完整时仍能进入游戏，有任一支持格式时保留录屏', () => {
    class Canvas {
      captureStream() {}
    }
    class Recorder {}
    const env = { HTMLCanvasElement: Canvas }
    expect(canRecordCanvas(env)).toBe(false)
    env.MediaRecorder = Recorder
    expect(canRecordCanvas(env)).toBe(false)
    for (const format of ['video/mp4', 'video/webm', 'video/other']) {
      Recorder.isTypeSupported = (mime) => mime === format
      expect(canRecordCanvas(env)).toBe(format !== 'video/other')
      expect(canRecordCanvas({ MediaRecorder: Recorder })).toBe(false)
    }
  })

  it('不开启常亮的核心保持原字节', () => {
    const original = new TextEncoder().encode('start()')
    expect(handleOptionalWakeLock(original)).toBe(original)
  })

  it('拒绝常亮时立即接管失败，并保留核心释放时引用的原 Promise', async () => {
    const pending = Promise.reject(new Error('denied'))
    const observe = vi.spyOn(pending, 'catch')
    const request = vi.fn(() => pending)
    const sandbox = { navigator: { wakeLock: { request } }, RPE: {} }
    const source = new TextEncoder().encode('RPE.sentinelPromise=navigator.wakeLock.request("screen")')
    runInNewContext(handleOptionalWakeLock(source), sandbox)
    expect(request).toHaveBeenCalledWith('screen')
    expect(observe).toHaveBeenCalledOnce()
    expect(sandbox.RPE.sentinelPromise).toBe(pending)
    await expect(pending).rejects.toThrow('denied')
  })
})
