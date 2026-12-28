import { expect, it } from 'vitest'
import { reportNote, reportTarget } from './messageReport'

const user = { id: 8, familyId: 20 }
const incoming = { id: 12, senderId: 3, content: 'private', payload: 'attachment' }

it('keeps only the locator for a room message or call card', () => {
  const target = reportTarget({ ...incoming, msgType: 'CALL', familyId: 30 }, user)
  expect(reportNote(target, user, 'PRIVACY')).toBe('PRIVACY:ROOM:12:8:20')
  expect(Object.keys(target).sort()).toEqual(['actor', 'channel', 'family', 'message', 'sender'])
})

it('rejects outgoing, unrelated and unpersisted messages', () => {
  for (const patch of [{ senderId: 8 }, { recipientId: 2 }, { id: -1 }, { id: Number.MAX_SAFE_INTEGER + 1 }]) {
    expect(reportTarget({ ...incoming, ...patch }, user)).toBeNull()
  }
})

it('requires the same account and household at submission', () => {
  const target = reportTarget({ ...incoming, recipientId: 8 }, user)
  expect(reportNote(target, user, 'HARM')).toBe('HARM:DM:12:8:20')
  expect(reportNote(target, user, 'free text')).toBeNull()
  expect(reportNote(target, { ...user, familyId: 21 }, 'HARM')).toBeNull()
  expect(reportNote(target, { ...user, id: 7 }, 'HARM')).toBeNull()
})
