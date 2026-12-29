import { describe, it, expect, vi } from 'vitest'
import { useAiConsent } from './useAiConsent'
import { privacyMessages } from './privacyMessages'

function setup() {
  const page = {
    userId: 7,
    familyId: 2,
    options: [
      {
        feature: 'CHAT',
        fallback: false,
        purpose: '对话',
        purposeEn: 'Chat',
        data: '问题',
        dataEn: 'Question',
        name: 'Home',
        origin: 'https://models.invalid',
        status: 'ASK',
        canAllow: true,
        canRevoke: false,
        revision: 'a'.repeat(64),
      },
    ],
  }
  const api = { aiConsent: vi.fn(async () => page), changeAiConsent: vi.fn() }
  const current = vi.fn(() => true)
  const state = useAiConsent({ userId: 7, familyId: 2, current, api })
  return { page, api, current, state }
}

describe('personal AI data permissions', () => {
  it('only writes an explicit confirmed choice and reloads the authoritative state', async () => {
    const { state, api, page } = setup()
    expect(api.aiConsent).not.toHaveBeenCalled()
    await state.refresh()
    const first = state.options.value[0]
    state.choose(first, false)
    expect(state.pending.value).toBeNull()
    state.choose(first, true)
    state.cancel()
    await state.confirm()
    expect(api.changeAiConsent).not.toHaveBeenCalled()
    const active = { ...first, status: 'ALLOWED', canRevoke: true, canAllow: false, revision: 'b'.repeat(64) }
    api.aiConsent.mockResolvedValueOnce({ ...page, options: [active] })
    state.choose(first, true)
    await state.confirm()
    expect(api.changeAiConsent).toHaveBeenCalledWith({
      userId: 7,
      familyId: 2,
      action: 'ALLOW',
      feature: 'CHAT',
      fallback: false,
      revision: first.revision,
    })
    expect(state.options.value[0].status).toBe('ALLOWED')
    state.choose(state.options.value[0], false)
    await state.confirm()
    expect(api.changeAiConsent).toHaveBeenLastCalledWith({
      userId: 7,
      familyId: 2,
      action: 'REVOKE',
      feature: 'CHAT',
      fallback: false,
      revision: active.revision,
    })
  })

  it('discards late reads and stale confirmations after changing household or leaving the page', async () => {
    const { state, current, api } = setup()
    const load = state.refresh()
    current.mockReturnValue(false)
    await load
    expect(state.options.value).toBeNull()
    current.mockReturnValue(true)
    await state.refresh()
    state.choose(state.options.value[0], true)
    state.dispose()
    expect(state.pending.value).toBeNull()
    await state.confirm()
    expect(api.changeAiConsent).not.toHaveBeenCalled()
  })

  it('does not infer consent from invalid, mismatched or duplicate results', async () => {
    const { state, api, page } = setup()
    const option = page.options[0]
    for (const changes of [
      { familyId: 9 },
      { userId: 1 },
      { options: [option, option] },
      { options: [{ ...option, origin: '' }] },
      { options: [{ ...option, status: 'OTHER' }] },
    ]) {
      api.aiConsent.mockResolvedValueOnce({ ...page, ...changes })
      await state.refresh()
      expect(state.failed.value).toBe(true)
      expect(state.options.value).toBeNull()
    }
  })

  it('permits withdrawing a removed binding without auto-retrying an uncertain write', async () => {
    const { state, api, page } = setup()
    const missing = { ...page.options[0], origin: '', name: '', status: 'UNAVAILABLE', fallback: true, canAllow: false, canRevoke: true }
    api.aiConsent.mockResolvedValueOnce({ ...page, options: [missing] })
    await state.refresh()
    api.changeAiConsent.mockRejectedValueOnce(new Error('offline'))
    state.choose(state.options.value[0], false)
    await state.confirm()
    expect(api.changeAiConsent).toHaveBeenCalledTimes(1)
    expect(api.changeAiConsent).toHaveBeenCalledWith(expect.objectContaining({ action: 'REVOKE', fallback: true }))
    expect(state.options.value).toBeNull()
    expect(state.failed.value).toBe(true)
  })

  it('provides both languages for all server statuses', () => {
    for (const locale of ['zh-CN', 'en']) {
      const messages = privacyMessages(locale)
      for (const status of ['ASK', 'ALLOWED', 'REVOKED', 'CHANGED', 'UNAVAILABLE']) {
        expect(messages['aiStatus' + status]).toBeTruthy()
      }
    }
  })
})
