import { it, expect } from 'vitest'
import { pack, unpack, state } from './sync'

function fixture() {
  return {
    id: crypto.randomUUID(),
    revision: crypto.randomUUID(),
    expires: Date.now() + 100000,
    size: 3,
    name: '家庭周报.txt',
    versions: [{ base: 0, number: 1, caption: '修改第一行', info: { txt: 2 }, options: {} }],
  }
}
it('round trips the original and a version without publishing local session data', async () => {
  const row = fixture(),
    file = await pack({ ...row, scope: 'hidden' }, async (_, n) => Uint8Array.from(n ? [4, 5] : [1, 2, 3]))
  const remote = { ...row, versions: 1, size: file.size }
  const bytes = await file.arrayBuffer()
  const { row: local, entries } = unpack(bytes, remote)
  expect(new TextDecoder().decode(bytes)).not.toContain('hidden')
  expect(entries.map((x) => [x.number, x.ext, ...x.bytes])).toEqual([
    [0, 'source', 1, 2, 3],
    [1, 'txt', 4, 5],
  ])
  expect(local.synced).toBe(row.revision)
  expect(() => unpack(bytes.slice(0, -1), remote)).toThrow()
  expect(() => unpack(bytes, { ...remote, id: crypto.randomUUID() })).toThrow()
})
it('prevents stale overwrite and distinguishes pending, remote, removed and concurrent edits', () => {
  const row = fixture(),
    other = crypto.randomUUID()
  expect(state(row)).toBe('local')
  expect(state({ ...row, synced: row.revision })).toBe('removed')
  expect(state({ ...row, synced: row.revision }, { revision: other })).toBe('newer')
  expect(state({ ...row, synced: other }, { revision: other })).toBe('pending')
  expect(state({ ...row, synced: other }, { revision: crypto.randomUUID() })).toBe('collision')
  expect(state(row, row)).toBe('pending')
  expect(state({ ...row, synced: row.revision }, row)).toBe('synced')
})
it('rejects invalid names, unexpected artifacts and partial packs', async () => {
  const row = fixture(),
    read = async () => new Uint8Array(2)
  await expect(pack({ ...row, name: '../test.txt' }, read)).rejects.toThrow()
  await expect(pack(row, read)).rejects.toThrow()
  row.versions[0].info = { exe: 2 }
  await expect(pack(row, read)).rejects.toThrow()
})
