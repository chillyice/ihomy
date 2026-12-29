import { describe, it, expect } from 'vitest'
import {
  bindingEntry,
  selectedItems,
  normalizeId,
  draftFrom,
  readLink,
  tagUrl,
  validCode,
  validId,
  reorder,
  removeEntry,
  targetLocation,
  kinds,
  dynamic,
} from './model'

const origin = 'https://ihomy.top'
const code = 'Qwerty1234567890_ab-CD'
const url = origin + '/n/' + code
describe('one tap links', () => {
  it('uses the exact configured HTTPS origin including the test port', () => {
    for (const site of [origin, 'https://192.168.10.2:19447', 'http://127.0.0.1:19491']) {
      expect(readLink(tagUrl(code, site), site)).toBe(code)
    }
    expect(tagUrl(code, 'http://ihomy.top')).toBe('')
    expect(tagUrl(code, 'https://u@ihomy.top')).toBe('')
    expect(readLink(url, 'https://review.ihomy.top')).toBeNull()
  })
  it.each([
    url + '/',
    url + '?action=write',
    url + '#',
    url.slice(0, -1),
    url + 'a',
    url.replace('.top', '.top.fake.test'),
    url.replace('.top', '.top@fake.test'),
    origin + '/n/../n/' + code,
    'ihomy://n/' + code,
    origin + '/n/%2F' + code,
    'javascript:alert(1)',
    null,
  ])('rejects non-canonical input %s', (raw) => expect(readLink(raw, origin)).toBeNull())
  it('requires an exact safe code and media-specific id', () => {
    expect(validCode(code)).toBe(true)
    expect(validCode(['a'.repeat(22)])).toBe(false)
    expect(validCode('a'.repeat(21) + '\n')).toBe(false)
    expect(validId('MEDIA', 'd'.repeat(32))).toBe(true)
    expect(validId('MEDIA', 100)).toBe(false)
    expect(validId('VIDEO', 'd'.repeat(32))).toBe(false)
    expect(validId('BOOK', 0)).toBe(false)
    expect(validId('ALBUM', '../../admin')).toBe(false)
  })
})
const entry = (kind, id = '123') => bindingEntry({ kind, id: dynamic.includes(kind) ? null : id, authorId: 17 })
describe('allowlisted actions', () => {
  for (const [kind, actions] of Object.entries(kinds))
    for (const action of actions) {
      it(kind + ' ' + action, () => {
        const e = entry(kind, kind === 'MEDIA' ? 'b'.repeat(32) : '123')
        e.ref.action = action
        const result = targetLocation(e, new Date(2026, 0, 9))
        if (kind === 'MESSAGE') return expect(result).toBeNull()
        expect(result.path).toMatch(/^\/(kitchen|cinema|plan|library|album|diary|item)(\/|$)/)
        if (kind === 'TODAY_MEALS' || action === 'ADD') expect(result.query.day).toBe('2026-01-09')
        if (action === 'COOK' || action === 'PLAY' || action === 'LESSON') expect(result.query.tap).toBe(action)
        if (kind === 'ANNIVERSARY') expect(result.query.kind).toBe('ANNIVERSARY')
        if (kind === 'DIARY') expect(result.path).toBe('/diary/book/17')
      })
    }
  it('never forwards an unrecognized type or action', () => {
    const e = entry('ITEM')
    for (const kind of ['javascript', 'constructor', '__proto__', 'HEALTH', '/vault']) {
      expect(targetLocation({ ...e, ref: { kind, id: '123', action: 'OPEN' } })).toBeNull()
    }
    expect(targetLocation({ ...e, content: null })).toBeNull()
    expect(targetLocation({ ...e, content: { id: 99 } })).toBeNull()
    e.ref.action = 'DELETE'
    expect(targetLocation(e)).toBeNull()
  })
  it('keeps the selected cover stable while rearranging or removing references', () => {
    const card = {
      theme: 1,
      glyph: '🍲',
      title: '  Test  ',
      enabled: true,
      coverIndex: 0,
      note: '',
      targets: [entry('RECIPE'), entry('ALBUM'), entry('BOOK')],
    }
    reorder(card, 0, 1)
    expect(card.coverIndex).toBe(1)
    expect(card.targets[1].ref.kind).toBe('RECIPE')
    removeEntry(card, 0)
    expect(card.coverIndex).toBe(0)
    removeEntry(card, 0)
    expect(card.coverIndex).toBe(-1)
    expect(draftFrom(card, 9)).toEqual({
      familyId: 9,
      code: null,
      revision: 0,
      theme: 1,
      glyph: '🍲',
      title: 'Test',
      enabled: true,
      coverIndex: -1,
      note: '',
      targets: [{ kind: 'BOOK', id: '123', action: 'READ' }],
    })
  })
})

it('opens only the requested box or item with mapped and normalized item records', () => {
  const milk = { id: 1, furniture_id: 21 },
    oats = { id: 2, furnitureId: 21 },
    other = { id: 3, furniture_id: 22 }
  const items = [milk, oats, other, { id: 4 }]
  expect(selectedItems(items, '21')).toEqual([milk, oats])
  expect(selectedItems(items, null, '3')).toEqual([other])
  expect(selectedItems(items, 'bogus')).toEqual([])
  expect(selectedItems(items)).toEqual([])
})
it('accepts the media library GUID but no added path or query', () => {
  const raw = 'ABCD1234-CAFE-CAFE-CAFE-ABCDEF123456'
  expect(normalizeId('MEDIA', raw)).toBe('abcd1234cafecafecafeabcdef123456')
  expect(validId('MEDIA', normalizeId('MEDIA', raw + '?'))).toBe(false)
})
