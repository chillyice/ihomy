import { describe, it, expect } from 'vitest'
import { destination, validInbox, snapshot, deletionReceipt, recognizedServer, version } from '../../store/policy'
import { messages } from '../../store/messages'
describe('Store boundary', () => {
  it('ignores unknown destinations and redirect parameters', () => {
    expect(destination('ihomy://plan?redirect=/ops')).toBe('/home')
    expect(destination('ihomy://timer')).toBe('/timer')
    for (const url of ['ihomy://book', 'ihomy://album/game', 'ihomy://chat', 'https://album', 'ihomy://constructor', 'ihomy://user@home'])
      expect(destination(url)).toBeNull()
  })
  it('rejects stale, foreign and mixed share payloads', () => {
    const p = { has: true, receivedAt: 10, storeOwner: '1:2', files: [{ mime: 'image/png' }] }
    expect(validInbox(p, '1:2', 11)).toBe(true)
    expect(validInbox(p, '1:3', 11)).toBe(false)
    expect(validInbox(p, '1:2', 3600010)).toBe(false)
    expect(validInbox({ ...p, files: [{ mime: 'text/plain' }] }, '1:2', 12)).toBe(false)
  })
  it('removes titles, contacts, private modules and shared items from widgets', () => {
    const i = { kind: 'PLAN', key: 'PLAN:1', date: '2026-01-01', title: 'private', members: ['private'] }
    const result = snapshot([i, { ...i, kind: 'LOAN' }, { ...i, shared: true }, { ...i, readOnly: true }], (s) => s)
    expect(result).toHaveLength(1)
    expect(JSON.stringify(result)).not.toContain('private')
  })
  it('uses independent high-entropy receipts without account information', () => {
    const first = deletionReceipt()
    expect(first).toMatch(/^[a-f0-9]{64}$/)
    expect(deletionReceipt()).not.toBe(first)
  })
  it('refuses to start against an unrelated or incomplete deployment', () => {
    const expected = { dedicated: true, version, region: 'test', backupDays: 30 }
    expect(recognizedServer(expected)).toBe(true)
    for (const change of [{ dedicated: false }, { version: 'unknown' }, { region: ' ' }, { backupDays: 31 }, { backupDays: '30' }])
      expect(recognizedServer({ ...expected, ...change })).toBe(false)
  })
  it('maintains translations in both languages', () => {
    expect(Object.keys(messages.en)).toEqual(Object.keys(messages['zh-CN']))
    for (const lang of Object.values(messages)) expect(Object.values(lang).every(Boolean)).toBe(true)
  })
})
