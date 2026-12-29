// Wire format: unsigned big-endian metadata length, UTF-8 metadata, then
// original bytes and each version's artifacts in the order of its info keys.
const cap = 24 * 1024 * 1024
const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/
function valid(ok) {
  if (!ok) throw Error('invalidPack')
}
function layout(meta) {
  valid(meta.format === 1 && uuid.test(meta.id) && uuid.test(meta.revision))
  valid(typeof meta.name === 'string' && meta.name.length <= 255 && /^[^/\\]+[.](csv|docx|xlsx|pdf|txt|md)$/i.test(meta.name))
  valid(Number.isSafeInteger(meta.expires) && meta.expires > Date.now() && meta.expires < Date.now() + 31 * 86400000)
  valid(Array.isArray(meta.versions) && meta.versions.length <= 100)
  const source = meta.name.split('.').pop().toLowerCase()
  const entries = [[0, 'source', meta.size]]
  for (const [i, v] of meta.versions.entries()) {
    valid(
      v.number === i + 1 &&
        Number.isInteger(v.base) &&
        v.base >= 0 &&
        v.base < v.number &&
        typeof v.caption === 'string' &&
        v.caption.length <= 1024,
    )
    valid(v.options && typeof v.options === 'object' && !Array.isArray(v.options))
    const keys = Object.keys(v.info)
    if (v.options.report) {
      valid(['csv', 'xlsx'].includes(source) && keys.length === 3 && ['docx', 'xlsx', 'png'].every((k) => keys.includes(k)))
      valid(['sheet', 'date', 'amount'].every((k) => Number.isInteger(v.options[k]) && v.options[k] >= 0 && v.options[k] < 100))
      valid(typeof v.options.unit === 'string' && v.options.unit.length <= 10)
    } else valid(keys.length === 1 && keys[0] === source && ['docx', 'xlsx', 'txt', 'md'].includes(source))
    for (const ext of keys) entries.push([v.number, ext, v.info[ext]])
  }
  for (const [, , size] of entries) valid(Number.isInteger(size) && size > 0 && size <= 8388608)
  return entries
}
export async function pack(row, read) {
  const { id, revision, name, expires, size, versions, at } = row
  const meta = { format: 1, id, revision, name, expires, size, versions, at }
  const files = layout(meta)
  const data = new TextEncoder().encode(JSON.stringify(meta))
  if (data.length > 65536 || files.reduce((total, x) => total + x[2], 4 + data.length) > cap) throw Error('syncLimit')
  const header = new DataView(new ArrayBuffer(4))
  header.setUint32(0, data.length)
  const blocks = [header, data]
  for (const [n, k, length] of files) {
    const bytes = await read(id, n, k)
    valid(bytes.length === length)
    blocks.push(bytes)
  }
  return new Blob(blocks, { type: 'application/octet-stream' })
}
export function unpack(buffer, remote) {
  valid(buffer.byteLength === remote.size && buffer.byteLength > 4 && buffer.byteLength <= cap)
  const length = new DataView(buffer).getUint32(0)
  valid(length > 0 && length <= 65536 && length + 4 < buffer.byteLength)
  const raw = new TextDecoder('utf-8', { fatal: true }).decode(new Uint8Array(buffer, 4, length))
  const meta = JSON.parse(raw)
  valid(meta.id === remote.id && meta.revision === remote.revision && meta.name === remote.name && meta.expires === remote.expires)
  const files = layout(meta)
  valid(meta.versions.length === remote.versions)
  let pos = 4 + length
  const entries = files.map(([number, ext, size]) => {
    const bytes = new Uint8Array(buffer.slice(pos, pos + size))
    pos += size
    return { number, ext, bytes }
  })
  valid(pos === buffer.byteLength)
  const { id, name, expires, size, versions, revision } = meta
  return { row: { id, name, expires, size, versions, revision, synced: revision, at: remote.updated }, entries }
}
export function state(row, remote) {
  if (!row) return 'cloud'
  if (!remote) return row.synced ? 'removed' : 'local'
  if (remote.revision === row.revision) return row.synced === row.revision ? 'synced' : 'pending'
  if (row.synced === remote.revision) return 'pending'
  if (row.revision === row.synced && row.synced) return 'newer'
  return 'collision'
}
