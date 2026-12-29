import { unzipSync, zipSync, strToU8 } from 'fflate'
import { crc32, loadPdfDocument, extractPdfText } from '../pdfTools'
import { csvTable } from './report'

const decode = (b) => new TextDecoder('utf-8', { fatal: true }).decode(b)
const elements = (node, name) => Array.from(node.getElementsByTagNameNS('*', name))
const first = (node, name) => node.getElementsByTagNameNS('*', name)[0]
const serialize = (doc) => strToU8(new XMLSerializer().serializeToString(doc))
function check(condition, reason = 'format') {
  if (!condition) throw Error(reason)
}
function parse(bytes) {
  check(bytes && bytes.length <= 5 * 1024 * 1024, 'limit')
  const s = decode(bytes)
  check(!/<!DOCTYPE|<!ENTITY|<\?xml-stylesheet/i.test(s), 'unsafe')
  const doc = new DOMParser().parseFromString(s, 'application/xml')
  check(!first(doc, 'parsererror'))
  return doc
}

// Preflight the central directory before allocating any inflated member.
function unpack(bytes) {
  check(bytes.length >= 22 && bytes.length <= 8388608, 'limit')
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
  const u16 = (i) => view.getUint16(i, true),
    u32 = (i) => view.getUint32(i, true)
  const end = bytes.length - 22
  check(u32(end) === 0x06054b50 && !u16(end + 4) && !u16(end + 6) && !u16(end + 20), 'unsafe')
  let pos = u32(end + 16),
    total = 0
  const count = u16(end + 10),
    entries = new Map(),
    names = new Set()
  check(count <= 350 && u16(end + 8) === count && pos + u32(end + 12) === end, 'limit')
  for (let i = 0; i < count; i++) {
    check(pos + 46 <= end && u32(pos) === 0x02014b50)
    const n = u16(pos + 28),
      offset = u32(pos + 42),
      compressed = u32(pos + 20),
      size = u32(pos + 24)
    const name = decode(bytes.subarray(pos + 46, pos + 46 + n))
    check(
      name &&
        !name.startsWith('/') &&
        !/[\\:%\0]/.test(name) &&
        !name.split('/').some((s) => ['..', '.', '__proto__', 'constructor', 'prototype'].includes(s)) &&
        !names.has(name.toLowerCase()),
      'unsafe',
    )
    names.add(name.toLowerCase())
    check(
      !/(?:vbaProject|activeX|embeddings|externalLinks|connections\.xml|oleObject|_xmlsignatures|\.bin$|\.exe$|\.zip$|\.docx$|\.xlsx$)/i.test(
        name,
      ),
      'unsafe',
    )
    check(!(u16(pos + 8) & 1) && [0, 8].includes(u16(pos + 10)) && offset + 30 <= u32(end + 16) && u32(offset) === 0x04034b50, 'unsafe')
    const start = offset + 30 + u16(offset + 26) + u16(offset + 28)
    check(
      start + compressed <= u32(end + 16) &&
        decode(bytes.subarray(offset + 30, offset + 30 + u16(offset + 26))) === name &&
        u16(offset + 8) === u16(pos + 10),
    )
    total += size
    check(total <= 16777216 && size <= 5242880 && size <= Math.max(65536, compressed * 180), 'limit')
    entries.set(name, { size, crc: u32(pos + 16) })
    pos += 46 + n + u16(pos + 30) + u16(pos + 32)
  }
  check(pos === end)
  const files = unzipSync(bytes, { filter: (f) => entries.get(f.name)?.size === f.originalSize })
  for (const [name, entry] of entries) {
    const b = files[name]
    check(b && b.length === entry.size && crc32(b) === entry.crc)
    if (name.endsWith('.rels')) {
      for (const r of elements(parse(b), 'Relationship')) {
        const target = r.getAttribute('Target') || ''
        check(!/^external$/i.test(r.getAttribute('TargetMode')) && !/^(?:\s*[a-z]+:|\/\/|\\\\)/i.test(target), 'unsafe')
      }
    }
  }
  const types = decode(files['[Content_Types].xml'])
  check(!/macroEnabled|vbaProject|oleObject/i.test(types), 'unsafe')
  return files
}

function wordParts(files) {
  const path = 'word/document.xml',
    doc = parse(files[path]),
    items = []
  check(doc.documentElement.localName === 'document')
  const paragraphs = elements(doc, 'p')
  check(paragraphs.length <= 6000, 'limit')
  const complex = elements(doc, 'fldChar').length || first(doc, 'instrText') || first(doc, 'altChunk')
  let tableIndex = 0
  const tables = new Map(elements(doc, 'tbl').map((el) => [el, ++tableIndex]))
  const rowNumbers = new Map()
  for (const tbl of tables.keys()) elements(tbl, 'tr').forEach((row, i) => rowNumbers.set(row, i + 1))
  paragraphs.forEach((p, i) => {
    const ts = elements(p, 't')
    const text = ts.map((n) => n.textContent).join('')
    if (!text.trim()) return
    let parent = p.parentElement,
      tag = 'P' + (i + 1),
      locked = !!complex
    while (parent) {
      if (parent.localName === 'tr') tag = 'R' + rowNumbers.get(parent) + ' · ' + tag
      if (parent.localName === 'tbl') tag = 'T' + tables.get(parent) + ' · ' + tag
      if (['sdt', 'ins', 'del', 'txbxContent', 'hyperlink', 'moveTo', 'moveFrom'].includes(parent.localName)) locked = true
      parent = parent.parentElement
    }
    if (
      ts.length !== 1 ||
      ts[0].parentNode?.parentNode !== p ||
      [...p.children].some((el) => !['pPr', 'r'].includes(el.localName)) ||
      elements(p, 'r').length !== 1 ||
      [...ts[0].parentNode.children].some((n) => !['rPr', 't'].includes(n.localName))
    )
      locked = true
    items.push({
      id: 'p' + i,
      tag,
      text,
      locked,
      set(value) {
        ts[0].setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve')
        ts[0].textContent = value
      },
    })
  })
  return { items, parts: new Map([[path, doc]]) }
}
function colNum(s) {
  return [...s].reduce((n, c) => n * 26 + c.charCodeAt(0) - 64, 0) - 1
}
function sheets(files) {
  const book = parse(files['xl/workbook.xml']),
    rels = parse(files['xl/_rels/workbook.xml.rels'])
  const shared = files['xl/sharedStrings.xml']
    ? elements(parse(files['xl/sharedStrings.xml']), 'si').map((el) =>
        elements(el, 't')
          .map((t) => t.textContent)
          .join(''),
      )
    : []
  const styles = files['xl/styles.xml'] ? parse(files['xl/styles.xml']) : null
  const richStrings = files['xl/sharedStrings.xml']
    ? new Set(elements(parse(files['xl/sharedStrings.xml']), 'si').flatMap((si, i) => (first(si, 'r') ? [i] : [])))
    : new Set()
  const formats = styles ? Array.from(first(styles, 'cellXfs')?.children || []).map((el) => Number(el.getAttribute('numFmtId'))) : []
  const custom = styles
    ? new Map(elements(styles, 'numFmt').map((el) => [+el.getAttribute('numFmtId'), el.getAttribute('formatCode')]))
    : new Map()
  const date1904 = ['1', 'true'].includes(first(book, 'workbookPr')?.getAttribute('date1904'))
  const parts = new Map(),
    items = [],
    tables = [],
    tabs = elements(book, 'sheet')
  check(tabs.length > 0 && tabs.length <= 24, 'limit')
  let count = 0
  for (const tab of tabs) {
    if (['hidden', 'veryHidden'].includes(tab.getAttribute('state'))) continue
    const name = tab.getAttribute('name')
    const rid = tab.getAttributeNS('http://schemas.openxmlformats.org/officeDocument/2006/relationships', 'id')
    const target = elements(rels, 'Relationship')
      .find((r) => r.getAttribute('Id') === rid)
      ?.getAttribute('Target')
    check(target && /^\/?(?:xl\/)?worksheets\/[^/]+\.xml$/.test(target), 'unsafe')
    const path = target.startsWith('/xl/') ? target.slice(1) : target.startsWith('xl/') ? target : 'xl/' + target
    const doc = parse(files[path])
    check(!parts.has(path))
    parts.set(path, doc)
    const protectedSheet = !!(
      first(doc, 'mergeCell') ||
      first(book, 'workbookProtection') ||
      Object.keys(files).some((path) => path.startsWith('xl/pivot')) ||
      first(doc, 'sheetProtection') ||
      first(doc, 'pivotTableParts') ||
      first(doc, 'dataValidations')
    )
    const addresses = new Set()
    const rows = new Map(),
      all = elements(doc, 'c')
    count += all.length
    check(count <= 50000, 'limit')
    for (const cell of all) {
      const addr = cell.getAttribute('r'),
        match = /^([A-Z]{1,3})([1-9]\d{0,6})$/.exec(addr)
      check(match && !addresses.has(addr))
      addresses.add(addr)
      const col = colNum(match[1]),
        line = Number(match[2])
      const key = name + '!' + addr,
        kind = cell.getAttribute('t') || 'n',
        v = first(cell, 'v'),
        formula = !!first(cell, 'f')
      let text = v?.textContent ?? ''
      if (kind === 's') {
        check(/^\d+$/.test(text) && shared[+text] != null)
        text = shared[+text]
      }
      if (kind === 'inlineStr')
        text = elements(cell, 't')
          .map((n) => n.textContent)
          .join('')
      if (!text && !formula) continue
      const fmt = formats[Number(cell.getAttribute('s') || 0)]
      const date = kind === 'n' && ((fmt >= 14 && fmt <= 17) || /y+.*[md]|[md].*y+/i.test(custom.get(fmt) || ''))
      if (date && text && Number.isFinite(+text) && +text >= 0 && +text < 2957000) {
        const days = Math.floor(+text)
        text = new Date(Date.UTC(date1904 ? 1904 : 1899, date1904 ? 0 : 11, date1904 ? 1 : days < 60 ? 31 : 30) + days * 86400000)
          .toISOString()
          .slice(0, 10)
      }
      const locked =
        protectedSheet ||
        formula ||
        date ||
        (kind === 's' && richStrings.has(Number(v.textContent))) ||
        !['s', 'inlineStr', 'n'].includes(kind) ||
        !!first(cell, 'r')
      items.push({
        id: path + '!' + addr,
        tag: key,
        text,
        formula,
        locked,
        numeric: kind === 'n' && !date,
        set(value) {
          if (kind === 'n') {
            check(/^-?\d{1,15}(?:\.\d+)?$/.test(value) && value.replace(/\D/g, '').length <= 15, 'money')
            v.textContent = value
          } else {
            cell.setAttribute('t', 'inlineStr')
            const inline = doc.createElementNS(cell.namespaceURI, 'is'),
              t = doc.createElementNS(cell.namespaceURI, 't')
            t.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve')
            t.textContent = value
            inline.appendChild(t)
            cell.replaceChildren(inline)
          }
        },
      })
      if (col < 100) {
        if (!rows.has(line)) rows.set(line, { line, cells: [] })
        rows.get(line).cells[col] = formula && !text ? '#N/A' : text
      }
    }
    const [head, ...rest] = [...rows.values()]
    if (head && rest.length) tables.push({ name, headers: Array.from(head.cells, (v) => v || ''), rows: rest })
  }
  return { items, parts, tables }
}

function office(bytes, ext) {
  const files = unpack(bytes)
  const result = ext === 'docx' ? wordParts(files) : sheets(files)
  check(result.items.length > 0, 'empty')
  return { ...result, files }
}
export function editOffice(bytes, ext, patches) {
  const { items, parts, files } = office(bytes, ext)
  const byId = new Map(items.map((item) => [item.id, item]))
  const changed = new Set()
  check(patches.length > 0 && patches.length <= 100, 'limit')
  for (const { id, before, after } of patches) {
    const item = byId.get(id)
    check(item && !item.locked && item.text === before && !changed.has(id), 'conflict')
    check(typeof after === 'string' && after.trim() && after.length <= 4000 && [...after].every((c) => c.charCodeAt(0) >= 32), 'format')
    item.set(after)
    changed.add(id)
  }
  for (const [path, doc] of parts) {
    if (ext === 'docx' || patches.some((p) => p.id.startsWith(path + '!'))) files[path] = serialize(doc)
  }
  const out = zipSync(files, { level: 4 })
  const readback = office(out, ext).items
  const expected = new Map(patches.map((p) => [p.id, p.after]))
  check(
    readback.length === items.length &&
      readback.every((item, i) => item.id === items[i].id && item.text === (expected.get(item.id) ?? items[i].text)),
    'conflict',
  )
  return out
}
export async function inspect(bytes, ext, progress = () => true) {
  check(bytes.length > 0 && bytes.length <= 8388608, 'limit')
  if (ext === 'csv') return { tables: [{ name: 'CSV', ...csvTable(bytes) }], items: [] }
  if (['docx', 'xlsx'].includes(ext)) {
    const { items, tables } = office(bytes, ext)
    return {
      items: items.map(({ id, text, tag, formula, locked, numeric }) => ({ id, text, tag, formula, locked, numeric })),
      tables: tables || [],
    }
  }
  const items = []
  if (ext === 'pdf') {
    check(decode(bytes.subarray(0, 5)) === '%PDF-')
    const doc = await loadPdfDocument(bytes.slice())
    try {
      check(doc.numPages <= 300, 'limit')
      let length = 0
      for (let i = 1; i <= doc.numPages; i++) {
        check(progress(i, doc.numPages), 'cancel')
        const [{ text }] = await extractPdfText(doc, [i])
        length += text.length
        check(length <= 1500000, 'limit')
        for (let j = 0; j < Math.max(1, text.length); j += 1200)
          items.push({ id: i + '-' + j, tag: 'P' + i + ' · ' + (1 + j / 1200), text: text.slice(j, j + 1200), locked: true })
      }
    } finally {
      await doc.loadingTask.destroy()
    }
  } else {
    check(['txt', 'md'].includes(ext))
    const text = decode(bytes)
    check(text.length <= 500000 && !text.includes('\0'), 'limit')
    const lines = text.split(/\r\n|\r|\n/)
    check(lines.length <= 20000, 'limit')
    lines.forEach((s, i) => {
      if (s.trim()) items.push({ id: String(i), tag: 'L' + (i + 1), text: s, locked: s.length > 4000 })
    })
  }
  check(items.length, 'empty')
  return { items, tables: [] }
}
export function editText(bytes, patches) {
  const lines = decode(bytes).split(/(\r\n|\r|\n)/)
  for (const p of patches) {
    const k = Number(p.id) * 2
    check(lines[k] === p.before && p.after.length <= 4000 && !/[\r\n]/.test(p.after), 'conflict')
    lines[k] = p.after
  }
  return strToU8((bytes[0] === 239 && bytes[1] === 187 && bytes[2] === 191 ? '\ufeff' : '') + lines.join(''))
}
