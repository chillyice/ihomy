import { it, expect, vi, afterEach } from 'vitest'
import { pollReply, watchReply } from './aiEvents'
vi.mock('./request', () => ({ default: { getUri: ({ url }) => url }, ensureFreshToken: vi.fn() }))
vi.mock('@/stores/user', () => ({ useUserStore: () => ({ token: 'test' }) }))
afterEach(() => vi.unstubAllGlobals())
it('handles split UTF-8 bytes and SSE frames', async () => {
  const payload = new TextEncoder().encode('data:{"id":"a","reply":"你好","status":"RUNNING"}\r\n\r\ndata:{"id":"a","status":"DONE"}\n\n')
  vi.stubGlobal(
    'fetch',
    vi.fn(
      async () =>
        new Response(
          new ReadableStream({
            start(c) {
              for (const b of payload) c.enqueue(Uint8Array.of(b))
              c.close()
            },
          }),
          { headers: { 'Content-Type': 'text/event-stream' } },
        ),
    ),
  )
  const apply = vi.fn()
  await watchReply('a', new AbortController().signal, apply)
  expect(apply).toHaveBeenCalledTimes(2)
  expect(apply.mock.calls[0][0].reply).toBe('你好')
})
it('does not open a stale account stream', async () => {
  const c = new AbortController()
  c.abort()
  vi.stubGlobal('fetch', vi.fn())
  await watchReply('a', c.signal, vi.fn())
  expect(fetch).not.toHaveBeenCalled()
})

it('recovers after a dropped snapshot and a gateway timeout without resending', async () => {
  vi.useFakeTimers()
  try {
    let active = true
    const read = vi
      .fn()
      .mockRejectedValueOnce({ code: 'ERR_NETWORK' })
      .mockRejectedValueOnce({ response: { status: 504 } })
      .mockResolvedValue({ status: 'DONE' })
    const warn = vi.fn()
    const result = pollReply(
      read,
      () => active,
      () => {
        active = false
      },
      warn,
    )
    await vi.runAllTimersAsync()
    await result
    expect(read).toHaveBeenCalledTimes(3)
    expect(warn).toHaveBeenCalledTimes(2)
  } finally {
    vi.useRealTimers()
  }
})
it('does not retry forbidden snapshots or render after a scope switch', async () => {
  vi.useFakeTimers()
  try {
    const apply = vi.fn()
    const read = vi.fn().mockRejectedValue({ response: { status: 403 } })
    const denied = expect(pollReply(read, () => true, apply, vi.fn())).rejects.toMatchObject({ response: { status: 403 } })
    await vi.runAllTimersAsync()
    await denied
    expect(read).toHaveBeenCalledOnce()
    let active = true
    const stale = pollReply(
      async () => {
        active = false
        return {}
      },
      () => active,
      apply,
      vi.fn(),
    )
    await vi.runAllTimersAsync()
    await stale
    expect(apply).not.toHaveBeenCalled()
  } finally {
    vi.useRealTimers()
  }
})
