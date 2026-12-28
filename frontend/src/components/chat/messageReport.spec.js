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

import { contentReportNote } from './messageReport'
it('binds content references to account and household without copying text', () => {
  const target = { kind: 'COMMENT', actor: 7, family: 9, id: 55, text: 'private' }
  const user = { id: 7, familyId: 9 }
  expect(contentReportNote(target, user, 'HARM')).toBe('HARM:COMMENT:7:9')
  for (const invalid of [{ actor: 8 }, { family: 3 }, { id: -1 }, { kind: 'DM' }]) {
    expect(contentReportNote({ ...target, ...invalid }, user, 'HARM')).toBeNull()
  }
  expect(contentReportNote(target, user, 'unknown')).toBeNull()
})
