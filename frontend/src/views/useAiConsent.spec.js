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
  const api = { aiConsent: vi.fn(async () => page), changeAiConsent: vi.fn(), allowAllAiConsent: vi.fn(), revokeAllAiConsent: vi.fn() }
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

  it('only confirms the displayed batch, leaving sensitive context, unavailable and granted rows alone', async () => {
    const { state, api, page } = setup()
    const chat = { ...page.options[0], batchable: true }
    const backup = { ...chat, fallback: true, status: 'REVOKED', revision: 'c'.repeat(64) }
    const context = { ...chat, feature: 'ASSISTANT_CONTEXT' }
    const allowed = { ...chat, feature: 'IMAGE', status: 'ALLOWED', canAllow: false, canRevoke: true }
    const missing = { ...chat, feature: 'ASR', status: 'UNAVAILABLE', canAllow: false }
    page.options = [chat, backup, context, allowed, missing]
    await state.refresh()
    expect(state.batch.value).toHaveLength(2)
    state.chooseAll()
    expect(state.pending.value.rows).toEqual([chat, backup])
    state.cancel()
    await state.confirm()
    expect(api.allowAllAiConsent).not.toHaveBeenCalled()
    state.chooseAll()
    await Promise.all([state.confirm(), state.confirm()])
    expect(api.allowAllAiConsent).toHaveBeenCalledExactlyOnceWith({
      userId: 7,
      familyId: 2,
      entries: [
        { feature: 'CHAT', fallback: false, revision: chat.revision },
        { feature: 'CHAT', fallback: true, revision: backup.revision },
      ],
    })
    expect(api.changeAiConsent).not.toHaveBeenCalled()
    expect(api.aiConsent).toHaveBeenCalledTimes(2)
  })

  it('does not batch on an old server, after a scope switch, or on an uncertain retry', async () => {
    const { state, api, current, page } = setup()
    await state.refresh()
    state.chooseAll()
    expect(state.pending.value).toBeNull()
    page.options[0].batchable = true
    await state.refresh()
    state.chooseAll()
    current.mockReturnValue(false)
    await state.confirm()
    expect(api.allowAllAiConsent).not.toHaveBeenCalled()
    current.mockReturnValue(true)
    state.chooseAll()
    api.allowAllAiConsent.mockRejectedValueOnce(new Error('stale'))
    await state.confirm()
    expect(state.failed.value).toBe(true)
    expect(state.batch.value).toEqual([])
    await state.refresh()
    expect(api.allowAllAiConsent).toHaveBeenCalledTimes(1)
    expect(api.changeAiConsent).not.toHaveBeenCalled()
  })

  it('only withdraws after confirmation and includes all active slots without recipient details', async () => {
    const { state, api, page } = setup()
    const active = { ...page.options[0], status: 'ALLOWED', canAllow: false, canRevoke: true }
    const removed = { ...active, fallback: true, name: '', origin: '', status: 'UNAVAILABLE', revision: 'b'.repeat(64) }
    const context = { ...active, feature: 'ASSISTANT_CONTEXT', batchable: false, revision: 'c'.repeat(64) }
    const changed = { ...active, feature: 'IMAGE', status: 'CHANGED', canAllow: true, batchable: true, revision: 'd'.repeat(64) }
    const ask = { ...page.options[0], feature: 'ITEM_FIND', batchable: true }
    const withdrawn = { ...ask, feature: 'ASR', status: 'REVOKED' }
    page.options = [active, removed, context, changed, ask, withdrawn]
    await state.refresh()
    expect(state.batch.value).toEqual([changed, ask, withdrawn])
    expect(state.revocable.value).toEqual([active, removed, context, changed])
    state.chooseRevokeAll()
    state.chooseAll()
    expect(state.pending.value).toEqual({ allow: false, rows: [active, removed, context, changed] })
    state.cancel()
    await state.confirm()
    expect(api.revokeAllAiConsent).not.toHaveBeenCalled()
    state.chooseRevokeAll()
    api.aiConsent.mockResolvedValueOnce({ ...page, options: [withdrawn] })
    await Promise.all([state.confirm(), state.confirm()])
    expect(api.revokeAllAiConsent).toHaveBeenCalledExactlyOnceWith({
      userId: 7,
      familyId: 2,
      entries: [
        { feature: 'CHAT', fallback: false, revision: active.revision },
        { feature: 'CHAT', fallback: true, revision: removed.revision },
        { feature: 'ASSISTANT_CONTEXT', fallback: false, revision: context.revision },
        { feature: 'IMAGE', fallback: false, revision: changed.revision },
      ],
    })
    expect(api.changeAiConsent).not.toHaveBeenCalled()
    expect(api.allowAllAiConsent).not.toHaveBeenCalled()
    expect(state.revocable.value).toEqual([])
    state.chooseRevokeAll()
    expect(state.pending.value).toBeNull()
  })

  it('does not withdraw a stale list, write after a switch, or retry a failed batch as single actions', async () => {
    const { state, api, current, page } = setup()
    const granted = { ...page.options[0], status: 'ALLOWED', canAllow: false, canRevoke: true }
    page.options = [granted, { ...granted, fallback: true }]
    await state.refresh()
    state.chooseRevokeAll()
    state.pending.value.rows.pop()
    await state.confirm()
    state.chooseRevokeAll()
    current.mockReturnValue(false)
    await state.confirm()
    expect(api.revokeAllAiConsent).not.toHaveBeenCalled()
    current.mockReturnValue(true)
    state.chooseRevokeAll()
    api.revokeAllAiConsent.mockRejectedValueOnce(new Error('offline'))
    await state.confirm()
    expect(state.failed.value).toBe(true)
    expect(state.revocable.value).toEqual([])
    await state.refresh()
    state.chooseRevokeAll()
    state.dispose()
    await state.confirm()
    expect(api.revokeAllAiConsent).toHaveBeenCalledTimes(1)
    expect(api.changeAiConsent).not.toHaveBeenCalled()
    expect(api.allowAllAiConsent).not.toHaveBeenCalled()
  })

  it('labels each compact model row and its disclosure in both languages', () => {
    for (const locale of ['zh-CN', 'en']) {
      const messages = privacyMessages(locale)
      for (const key of ['aiAbout', 'aiShortMain', 'aiShortBackup', 'aiPending', 'aiChanged', 'aiUnavailable']) {
        expect(messages[key]).toBeTruthy()
      }
      expect(messages.aiShortMain).not.toBe(messages.aiShortBackup)
      expect(messages.aiChanged).not.toBe(messages.aiStatusCHANGED)
    }
  })

  it('provides both languages for all server statuses', () => {
    for (const locale of ['zh-CN', 'en']) {
      const messages = privacyMessages(locale)
      for (const key of [
        'aiAll',
        'aiAllCount',
        'aiAllTitle',
        'aiAllHint',
        'aiAllRegrant',
        'aiRevokeAllCount',
        'aiRevokeAllTitle',
        'aiConfirmRevokeAll',
      ])
        expect(messages[key]).toBeTruthy()
      for (const status of ['ASK', 'ALLOWED', 'REVOKED', 'CHANGED', 'UNAVAILABLE']) {
        expect(messages['aiStatus' + status]).toBeTruthy()
      }
    }
  })
})
