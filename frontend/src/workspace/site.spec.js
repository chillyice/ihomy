import { describe, it, expect, vi } from 'vitest'
import { allowedOrigin, canBootDemo, proveWorkspace, isReviewHost } from './site'
const origin = 'https://review.example.invalid'
const cycle = 'review/2f357496-c235-45f2-8771-341752b1f187'
const ok = { ok: true, redirected: false, url: origin + '/api/public/health', headers: { get: () => cycle } }
const storage = (prior = null) => ({ getItem: () => prior, setItem: vi.fn() })
describe('workspace isolation', () => {
  it('permits only a canonical configured review site', () => {
    expect(allowedOrigin(origin)).toBe(origin)
    expect(isReviewHost('review-stage.example.invalid')).toBe(true)
    expect(isReviewHost('ihomy.top')).toBe(false)
    for (const value of [
      null,
      undefined,
      '',
      'https://ihomy.top',
      'https://review.example.invalid@ihomy.top',
      'http://review.example.invalid',
      origin + '/',
      origin + ':443',
      origin + '?site=other',
      origin + '\n',
    ])
      expect(allowedOrigin(value)).toBeNull()
  })
  it('rejects mismatched API, hosted sessions, service workers and native shells', () => {
    const base = { origin, approved: origin, api: '/api' }
    expect(canBootDemo(base)).toBe(true)
    for (const extra of [
      { origin: 'https://ihomy.top' },
      { approved: null },
      { api: 'https://ihomy.top/api' },
      { hosted: true },
      { native: true },
      { worker: true },
    ])
      expect(canBootDemo({ ...base, ...extra })).toBe(false)
  })
  it('requests only the isolated health resource without credentials or redirects', async () => {
    const call = vi.fn().mockResolvedValue(ok)
    const state = storage()
    expect(await proveWorkspace(origin, call, state)).toBe(true)
    expect(call).toHaveBeenCalledWith(
      ok.url,
      expect.objectContaining({ credentials: 'omit', cache: 'no-store', redirect: 'error', mode: 'same-origin' }),
    )
    expect(state.setItem).toHaveBeenCalledWith('ihomy.review.cycle', cycle)
  })
  it('rejects a cancelled workspace check before dispatch and after a late success', async () => {
    const controller = new AbortController()
    const state = storage()
    const call = vi.fn().mockResolvedValue(ok)
    const pending = proveWorkspace(origin, call, state, controller.signal)
    controller.abort()
    expect(await pending).toBe(false)
    expect(await proveWorkspace(origin, call, state, controller.signal)).toBe(false)
    expect(call).toHaveBeenCalledTimes(1)
    expect(state.setItem).not.toHaveBeenCalled()
  })
  it('never retries production or rewrites storage when admission fails', async () => {
    for (const response of [
      { ok: false },
      { redirected: true },
      { url: 'https://ihomy.top/api/public/health' },
      { headers: { get: () => null } },
      { headers: { get: () => 'review/bad' } },
    ]) {
      const state = storage()
      const call = vi.fn().mockResolvedValue({ ...ok, ...response })
      expect(await proveWorkspace(origin, call, state)).toBe(false)
      expect(call).toHaveBeenCalledTimes(1)
      expect(state.setItem).not.toHaveBeenCalled()
    }
    expect(
      await proveWorkspace(
        origin,
        async () => {
          throw new Error()
        },
        storage(),
      ),
    ).toBe(false)
    expect(await proveWorkspace(origin, async () => ok, storage('stale'))).toBe(false)
    expect(
      await proveWorkspace(origin, async () => ok, {
        getItem() {
          throw new Error()
        },
      }),
    ).toBe(false)
  })
})
