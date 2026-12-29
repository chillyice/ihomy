import { cinemaSource } from '@/utils/cinemaDetail'
export function normalizeId(kind, id) {
  return kind === 'MEDIA' && cinemaSource(id) === 'media' ? String(id).replaceAll('-', '').toLowerCase() : id
}

// The only routes a physical tag may target. No user-authored URL, script or credentials.
export const kinds = {
  RECIPE: ['COOK', 'OPEN', 'LESSON', 'ADD'],
  VIDEO: ['PLAY', 'OPEN'],
  MEDIA: ['PLAY', 'OPEN'],
  ALBUM: ['OPEN'],
  BOOK: ['READ', 'OPEN'],
  ITEM: ['OPEN'],
  BOX: ['OPEN'],
  ANNIVERSARY: ['OPEN'],
  DIARY: ['OPEN'],
  MESSAGE: ['OPEN'],
  TODAY_MEALS: ['OPEN'],
  TODAY_TASKS: ['OPEN'],
  CINEMA: ['OPEN'],
  KITCHEN: ['OPEN'],
}
export const symbols = {
  RECIPE: '🍳',
  VIDEO: '🎥',
  MEDIA: '🎬',
  ALBUM: '📷',
  BOOK: '📖',
  ITEM: '🔎',
  BOX: '📦',
  ANNIVERSARY: '🎂',
  DIARY: '📔',
  MESSAGE: '💌',
  TODAY_MEALS: '🥗',
  TODAY_TASKS: '📅',
  CINEMA: '🎟️',
  KITCHEN: '🥘',
}
export const dynamic = ['MESSAGE', 'TODAY_MEALS', 'TODAY_TASKS', 'CINEMA', 'KITCHEN']
export const resources = Object.keys(kinds).filter((k) => !dynamic.includes(k))
export const validCode = (value) => typeof value === 'string' && /^[A-Za-z0-9_-]{22}$/.test(value)
export const validId = (kind, id) =>
  kind === 'MEDIA' ? /^[a-fA-F0-9]{32}$/.test(String(id)) : /^[1-9]\d{0,18}$/.test(String(id)) && Number.isSafeInteger(Number(id))
export function tagUrl(code, origin = location.origin) {
  if (!validCode(code)) return ''
  try {
    const url = new URL(origin)
    if (
      url.origin !== origin ||
      (url.protocol !== 'https:' && !(['localhost', '127.0.0.1'].includes(url.hostname) && url.protocol === 'http:'))
    )
      return ''
    return origin + '/n/' + code
  } catch {
    return ''
  }
}
export function readLink(raw, origin = location.origin) {
  if (typeof raw !== 'string') return null
  const code = raw.slice(-22)
  return validCode(code) && tagUrl(code, origin) === raw ? code : null
}
export function today(date = new Date()) {
  return [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-')
}
export function targetLocation({ ref, content }, date = new Date()) {
  if (!ref || !content || !Object.hasOwn(kinds, ref.kind) || !kinds[ref.kind].includes(ref.action)) return null
  const { kind, id, action } = ref
  if (!dynamic.includes(kind) && (!validId(kind, id) || String(content.id) !== String(id))) return null
  const extra = action === 'OPEN' ? {} : { tap: action }
  switch (kind) {
    case 'RECIPE':
      return action === 'ADD'
        ? { path: '/kitchen/meal', query: { day: today(date), add: String(id) } }
        : { path: '/kitchen/recipe/' + id, query: extra }
    case 'MEDIA':
    case 'VIDEO':
      return { path: '/cinema/' + id, query: extra }
    case 'ALBUM':
      return { path: '/album/' + id }
    case 'BOOK':
      return { path: '/library', query: { book: String(id), tap: action } }
    case 'ITEM':
      return { path: '/item', query: { tap: 'OPEN', itemId: String(id) } }
    case 'BOX':
      return { path: '/item', query: { tap: 'OPEN', box: String(id) } }
    case 'ANNIVERSARY':
      return { path: '/plan', query: { tab: 'anniversary', kind: 'ANNIVERSARY', id: String(id) } }
    case 'DIARY':
      return validId('DIARY', content.authorId) ? { path: '/diary/book/' + content.authorId, query: { entry: String(id) } } : null
    case 'TODAY_MEALS':
      return { path: '/kitchen/meal', query: { day: today(date) } }
    case 'TODAY_TASKS':
      return { path: '/plan', query: { tab: 'today' } }
    case 'CINEMA':
      return { path: '/cinema' }
    case 'KITCHEN':
      return { path: '/kitchen' }
    default:
      return null
  }
}
export function bindingEntry(choice) {
  const { kind, id } = choice
  return { ref: { kind, id: id == null ? null : String(id), action: kinds[kind][0] }, content: choice }
}
export function draftFrom(card, familyId) {
  return {
    familyId,
    code: card.code ?? null,
    revision: card.revision ?? 0,
    title: card.title.trim(),
    note: card.note.trim(),
    theme: card.theme,
    glyph: card.glyph.trim(),
    coverIndex: card.coverIndex,
    enabled: card.enabled,
    targets: card.targets.map(({ ref }) => ({ kind: ref.kind, id: ref.id, action: ref.action })),
  }
}
export function removeEntry(card, index) {
  if (card.coverIndex === index) card.coverIndex = -1
  else if (card.coverIndex > index) card.coverIndex--
  card.targets.splice(index, 1)
}
export function reorder(card, index, step) {
  const next = index + step
  if (next < 0 || next >= card.targets.length) return
  if (card.coverIndex === index) card.coverIndex = next
  else if (card.coverIndex === next) card.coverIndex = index
  const [picked] = card.targets.splice(index, 1)
  card.targets.splice(next, 0, picked)
}

// /item/list returns mapped SQL columns; a normalized response may use camelCase.
export function selectedItems(items, box, itemId) {
  const id = box || itemId
  if (!validId('ITEM', id)) return []
  return items.filter((row) => String(box ? (row.furniture_id ?? row.furnitureId) : row.id) === String(id))
}
