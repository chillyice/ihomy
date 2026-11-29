import { describe, expect, it } from 'vitest'
import { SAVE_FILE_KIND, SAVE_MAX_BYTES, applySaveFile, buildSaveFile, listSaveKeys, parseSaveFile, saveFileName } from './saveFile'

/** 最小 localStorage 替身:node 环境没有真 storage */
function fakeStorage(initial = {}) {
  const map = new Map(Object.entries(initial))
  return {
    get length() {
      return map.size
    },
    key: (i) => [...map.keys()][i] ?? null,
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    dump: () => Object.fromEntries(map),
  }
}

const STORE = {
  'ihomy:games:2048:state:4:v1': '{"grid":[2,4]}',
  'ihomy:games:2048:best:8:v1': '{"score":9000}',
  'ihomy:games:sudoku:v1': '{"cells":[]}',
  'ihomy:games:cat:v1': 'BOARD',
  'ihomy:games:cards:mode:v1': 'klondike',
  'ihomy:games:lastRoomGame': '4',
  'ihomy:games:eight-ball:room:12:7': '{"balls":[]}',
  'ihomy:pref:home.layout.v3': '{"a":1}',
  'ihomy-theme': 'warm',
}

describe('saveFile', () => {
  it('lists only save keys and drops prefs and room state', () => {
    expect(listSaveKeys(fakeStorage(STORE))).toEqual(['ihomy:games:2048:best:8:v1', 'ihomy:games:2048:state:4:v1', 'ihomy:games:sudoku:v1'])
  })

  it('returns null when there is nothing to export', () => {
    expect(buildSaveFile({ storage: fakeStorage({ 'ihomy:games:cat:v1': 'BOARD' }) })).toBeNull()
    expect(buildSaveFile({ storage: null })).toBeNull()
  })

  it('builds a versioned file with metadata and string values', () => {
    const built = buildSaveFile({ storage: fakeStorage(STORE), now: Date.UTC(2026, 10, 29, 15, 10), appVersion: 'V15.65' })
    expect(built.count).toBe(3)
    expect(built.file).toMatchObject({
      app: 'ihomy',
      kind: SAVE_FILE_KIND,
      version: 1,
      exportedAt: '2026-11-29T15:10:00.000Z',
      appVersion: 'V15.65',
    })
    expect(built.file.keys['ihomy:games:sudoku:v1']).toBe('{"cells":[]}')
    expect(built.file.keys['ihomy:games:cat:v1']).toBeUndefined()
  })

  it('names the download file by local time', () => {
    expect(saveFileName(new Date(2026, 10, 29, 7, 5).getTime())).toBe('ihomy-mini-games-20261129-0705.json')
  })

  it('round-trips a built file through parse and apply', () => {
    const built = buildSaveFile({ storage: fakeStorage(STORE) })
    const text = JSON.stringify(built.file)
    const parsed = parseSaveFile(text)
    expect(parsed.ok).toBe(true)
    expect(parsed.count).toBe(3)

    const target = fakeStorage()
    expect(applySaveFile(parsed.file, target)).toBe(3)
    expect(target.dump()).toEqual(built.file.keys)
  })

  it('rejects non-save payloads with reason codes', () => {
    expect(parseSaveFile('').reason).toBe('EMPTY')
    expect(parseSaveFile('   ').reason).toBe('EMPTY')
    expect(parseSaveFile('not json').reason).toBe('NOT_JSON')
    expect(parseSaveFile('[1,2]').reason).toBe('NOT_JSON')
    expect(parseSaveFile(JSON.stringify({ app: 'ihomy', kind: 'other', version: 1, keys: {} })).reason).toBe('NOT_SAVE_FILE')
    expect(parseSaveFile(JSON.stringify({ app: 'ihomy', kind: SAVE_FILE_KIND, version: 99, keys: {} })).reason).toBe('BAD_VERSION')
    expect(parseSaveFile(JSON.stringify({ app: 'ihomy', kind: SAVE_FILE_KIND, version: 1 })).reason).toBe('NO_KEYS')
    expect(parseSaveFile(JSON.stringify({ app: 'ihomy', kind: SAVE_FILE_KIND, version: 1, keys: [] })).reason).toBe('NO_KEYS')
  })

  it('ignores foreign keys and non-string values on import', () => {
    const parsed = parseSaveFile(
      JSON.stringify({
        app: 'ihomy',
        kind: SAVE_FILE_KIND,
        version: 1,
        keys: {
          'ihomy:games:sudoku:v1': '{"cells":[]}',
          'ihomy:pref:home.layout.v3': '{"a":1}',
          'ihomy:games:cat:v1': 'BOARD',
          'ihomy:games:minesweeper:state:v1': 42,
        },
      }),
    )
    expect(parsed.ok).toBe(true)
    expect(Object.keys(parsed.file.keys)).toEqual(['ihomy:games:sudoku:v1'])
  })

  it('guards the file size and key count', () => {
    const huge = JSON.stringify({ app: 'ihomy', kind: SAVE_FILE_KIND, version: 1, keys: {}, pad: 'x'.repeat(SAVE_MAX_BYTES) })
    expect(parseSaveFile(huge).reason).toBe('TOO_LARGE')

    const keys = {}
    for (let i = 0; i < 301; i += 1) keys[`ihomy:games:bulk:${i}:v1`] = '1'
    expect(parseSaveFile(JSON.stringify({ app: 'ihomy', kind: SAVE_FILE_KIND, version: 1, keys })).reason).toBe('TOO_MANY_KEYS')
  })
})
