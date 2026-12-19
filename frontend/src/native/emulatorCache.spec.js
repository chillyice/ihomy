import { afterEach, describe, expect, it, vi } from 'vitest'
import { clearEmulatorCache, emulatorCacheUsage } from './emulatorCache'

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

// 仅模拟用到的 IDB 事件。用单独的事务完成事件检验清理不能在发出 clear 时就报告成功。
function mockDatabases(dbs, failCommit = false) {
  const abort = vi.fn()
  const close = vi.fn()
  const open = vi.fn((name) => {
    const request = {}
    queueMicrotask(() => {
      const tables = dbs[name]
      if (!tables) {
        request.transaction = { abort }
        request.onupgradeneeded()
        request.onerror({ preventDefault() {} })
        return
      }
      request.result = {
        close,
        objectStoreNames: { contains: (key) => Object.hasOwn(tables, key) },
        transaction(key, mode) {
          const records = tables[key]
          const tx = {
            objectStore: () => ({
              clear() {
                if (mode !== 'readwrite') throw new Error('readonly')
                queueMicrotask(() => {
                  if (failCommit) return tx.onabort()
                  records.clear()
                  tx.oncomplete()
                })
              },
              openCursor() {
                const cursor = {}
                const entries = records.entries()
                const next = () => {
                  const entry = entries.next()
                  cursor.result = entry.done ? null : { key: entry.value[0], value: entry.value[1], continue: next }
                  cursor.onsuccess()
                  if (entry.done) tx.oncomplete()
                }
                queueMicrotask(next)
                return cursor
              },
            }),
          }
          return tx
        },
      }
      request.onsuccess()
    })
    return request
  })
  vi.stubGlobal('indexedDB', { open })
  return { open, abort, close }
}

describe('模拟器下载缓存', () => {
  it('按真实字节统计核心、ROM 和 BIOS，清理保留存档与其它表', async () => {
    const saves = new Map([['game.state', { data: new ArrayBuffer(300) }]])
    const { open, close } = mockDatabases({
      'EmulatorJS-core': {
        core: new Map([
          ['?EJS_KEYS!', ['core.data']],
          ['core.data', { data: new Uint8Array(13), version: 123 }],
        ]),
        saves,
      },
      'EmulatorJS-roms': { rom: new Map([['game.gba', { data: new ArrayBuffer(20), 'content-length': '99' }]]) },
      'EmulatorJS-bios': { bios: new Map([['bios.bin', { data: new Blob(['abc']) }]]) },
      'EmulatorJS-states': { states: saves },
    })
    expect(await emulatorCacheUsage()).toEqual({ group: 'emulator', bytes: 36, count: 3 })
    await clearEmulatorCache()
    expect(await emulatorCacheUsage()).toEqual({ group: 'emulator', bytes: 0, count: 0 })
    expect(saves.size).toBe(1)
    expect(new Set(open.mock.calls.flat())).toEqual(new Set(['EmulatorJS-core', 'EmulatorJS-roms', 'EmulatorJS-bios']))
    expect(close).toHaveBeenCalledTimes(9)
  })

  it('无 IndexedDB 或从未运行模拟器时不创建空库，缺表也能关闭连接', async () => {
    vi.stubGlobal('indexedDB', undefined)
    expect(await emulatorCacheUsage()).toMatchObject({ bytes: 0, count: 0 })
    await clearEmulatorCache()
    const { abort, close } = mockDatabases({ 'EmulatorJS-core': {} })
    expect(await emulatorCacheUsage()).toMatchObject({ bytes: 0, count: 0 })
    await clearEmulatorCache()
    expect(abort).toHaveBeenCalledTimes(4)
    expect(close).toHaveBeenCalledTimes(2)
  })

  it('事务中止时不报告清理成功，仍关闭连接', async () => {
    const { close } = mockDatabases({ 'EmulatorJS-core': { core: new Map() } }, true)
    await expect(clearEmulatorCache()).rejects.toThrow('emulator-cache-aborted')
    expect(close).toHaveBeenCalledOnce()
  })

  it.each(['blocked', 'timeout'])('锁解除后关闭迟到的连接，不继续执行清理（%s）', async (reason) => {
    vi.useFakeTimers()
    const close = vi.fn()
    const request = { result: { close } }
    vi.stubGlobal('indexedDB', { open: () => request })
    const clear = clearEmulatorCache()
    if (reason === 'blocked') request.onblocked()
    else vi.advanceTimersByTime(8000)
    await expect(clear).rejects.toThrow('emulator-cache-blocked')
    request.onsuccess()
    expect(close).toHaveBeenCalledOnce()
  })
})
