import { afterEach, beforeEach, it, expect, vi } from 'vitest'
import { availability, exchange, readMessage, shareLink, statusOf, openNativeGuide } from './nfc'
import { hostSession } from '@/native/hostSession'
const env = vi.hoisted(() => ({ host: false }))
vi.mock('@/native/hostSession', () => ({
  get isHostedPage() {
    return env.host
  },
  hostSession: vi.fn(),
}))
const code = 'Qwerty1234567890_ab-CD'
const origin = 'https://ihomy.top',
  url = origin + '/n/' + code
const record = { recordType: 'url', data: new TextEncoder().encode(url) }
let instance
beforeEach(() => {
  vi.stubGlobal('isSecureContext', true)
  vi.stubGlobal('location', { origin })
  vi.stubGlobal(
    'NDEFReader',
    class {
      constructor() {
        instance = this
      }
      write = vi.fn().mockResolvedValue(null)
      scan = vi.fn().mockResolvedValue(null)
    },
  )
  env.host = false
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})
it('reads one URI only', () => {
  expect(readMessage({ records: [record] }, origin)).toBe(code)
  for (const records of [[], [record, record], [{ ...record, recordType: 'text' }], [{ ...record, data: new Uint8Array([255]) }]])
    expect(readMessage({ records }, origin)).toBeNull()
})
it('writes only a URI with overwrite off by default', async () => {
  for (const overwrite of [undefined, true]) {
    const abort = new AbortController()
    expect(await exchange({ code, overwrite, signal: abort.signal })).toEqual({ status: 'written' })
    expect(instance.write).toHaveBeenCalledWith(
      { records: [{ recordType: 'url', data: url }] },
      { overwrite: !!overwrite, signal: abort.signal },
    )
  }
})
it('rejects invalid codes before starting', async () => {
  expect((await exchange({ code: 'bad', signal: new AbortController().signal })).status).toBe('invalid')
})
it('cancels the scan and ignores late events', async () => {
  const abort = new AbortController(),
    pending = exchange({ signal: abort.signal })
  abort.abort()
  expect(await pending).toEqual({ status: 'cancelled' })
  expect(instance.onreading).toBeNull()
})
it('opens only the scanned same-site code', async () => {
  const abort = new AbortController(),
    pending = exchange({ signal: abort.signal })
  instance.onreading({ message: { records: [record] } })
  expect(await pending).toEqual({ status: 'ok', code })
  expect(instance.onreadingerror).toBeNull()
})
it('falls back to QR on an unsupported browser', async () => {
  vi.stubGlobal('NDEFReader', undefined)
  expect(await availability()).toBe('unsupported')
  expect((await exchange({ signal: new AbortController().signal })).status).toBe('unsupported')
})
it('sends a bounded action to the native host without passing an arbitrary URL', async () => {
  env.host = true
  hostSession.mockResolvedValue({ status: 'ok' })
  expect(await exchange({ code, signal: new AbortController().signal })).toEqual({ status: 'ok' })
  expect(hostSession).toHaveBeenCalledWith('touchWrite', '', null, { code, overwrite: false })
  expect(await shareLink(code, 'Test')).toBe('ok')
  expect(hostSession).toHaveBeenCalledWith('touchShare', '', null, { code })
  hostSession.mockResolvedValue({ status: 'ok', code: 'javascript:alert(1)' })
  expect(await exchange({ signal: new AbortController().signal })).toEqual({ status: 'invalid' })
})
it.each([
  ['NotAllowedError', 'permission'],
  ['NotSupportedError', 'unsupported'],
  ['AbortError', 'cancelled'],
  ['NotReadableError', 'removed'],
  ['Other', 'failed'],
])('reports %s', (name, status) => expect(statusOf({ name })).toBe(status))

it('hands only a recipe reference to a native voice guide and falls back on a browser', async () => {
  expect(await openNativeGuide(code, 32)).toBe('fallback')
  env.host = true
  expect(await openNativeGuide(code, '../../')).toBe('fallback')
  expect(hostSession).not.toHaveBeenCalled()
  hostSession.mockResolvedValueOnce({ status: 'ok' })
  expect(await openNativeGuide(code, 32)).toBe('ok')
  expect(hostSession).toHaveBeenCalledWith('touchCook', '', null, { code, recipeId: '32' })
  hostSession.mockResolvedValueOnce({ status: 'hidden' })
  expect(await openNativeGuide(code, 32)).toBe('hidden')
})
it('rechecks native NFC availability after first frame initialization', async () => {
  env.host = true
  hostSession.mockResolvedValueOnce({ status: 'cancelled' }).mockResolvedValueOnce({ status: 'unsupported' })
  expect(await availability()).toBe('unsupported')
  expect(hostSession).toHaveBeenCalledTimes(2)
})
