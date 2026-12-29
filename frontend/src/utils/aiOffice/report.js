import { parseCsv } from '../csvLite'
import { zipSync, strToU8 } from 'fflate'

export function csvTable(bytes) {
  if (bytes.byteLength > 2097152) throw Error('limit')
  const text = new TextDecoder('utf-8', { fatal: true }).decode(bytes)
  if (text.includes('\0') || (text.match(/"/g)?.length || 0) % 2 || (text.match(/[,\n]/g)?.length || 0) > 400000) throw Error('format')
  const { headers, rows } = parseCsv(text)
  rows.shift()
  if (rows.length > 50000 || headers.length > 100) throw Error('limit')
  if (!headers.length || !rows.length || rows.some((r) => r.cells.length !== headers.length)) throw Error('format')
  return { headers, rows }
}

function cents(value) {
  const s = String(value).trim()
  if (!/^[+-]?(?:\d{1,12}|\d{1,3}(?:,\d{3}){1,3})(?:\.\d{1,2})?$/.test(s)) throw Error('money')
  const [a, b = ''] = s.replace(/[-+,]/g, '').split('.')
  return BigInt(a + b.padEnd(2, '0')) * (s.startsWith('-') ? -1n : 1n)
}
function decimal(n) {
  const s = String(n < 0n ? -n : n).padStart(3, '0')
  return (n < 0n ? '-' : '') + s.slice(0, -2) + '.' + s.slice(-2)
}
function period(key) {
  const m = /^(\d{4})[-/](\d{1,2})(?:[-/](\d{1,2}))?$/.exec(String(key).trim())
  if (!m) throw Error('date')
  const y = +m[1],
    mon = +m[2],
    day = +(m[3] || 1)
  if (y < 1000 || mon < 1 || mon > 12 || day < 1 || day > new Date(Date.UTC(y, mon, 0)).getUTCDate()) throw Error('date')
  return y * 12 + mon - 1
}
function change(current, previous) {
  if (!previous) return null
  const v = (current - previous) * 10000n
  const p = previous < 0n ? -previous : previous
  const abs = ((v < 0n ? -v : v) + p / 2n) / p
  return decimal(v < 0n !== previous < 0n ? -abs : abs).replace(/\.?0+$/, '') + '%'
}

export function aggregate(table, { date, amount, refunds }) {
  if (date === amount || !table.headers[date] || !table.headers[amount]) throw Error('columns')
  const totals = new Map(),
    detail = new Map()
  let missing = 0,
    excluded = 0
  for (const { line, cells } of table.rows) {
    if (!String(cells[amount] ?? '').trim()) {
      missing++
      continue
    }
    try {
      const n = cents(cells[amount])
      if (!refunds && n < 0n) {
        excluded++
        continue
      }
      const month = period(cells[date])
      if (!detail.has(month)) detail.set(month, [])
      detail.get(month).push({ line, value: decimal(n) })
      totals.set(month, (totals.get(month) || 0n) + n)
    } catch (e) {
      e.row = line
      throw e
    }
  }
  if (!totals.size || totals.size > 12) throw Error('months')
  const data = [...totals.keys()]
    .sort((a, b) => a - b)
    .map((k) => ({
      key: k,
      month: Math.floor(k / 12) + '-' + String((k % 12) + 1).padStart(2, '0'),
      value: decimal(totals.get(k)),
      change: change(totals.get(k), totals.get(k - 1)),
      details: detail.get(k),
    }))
  return { data, missing, excluded, count: table.rows.length }
}

// Numeric labels stay separate from the scaled canvas coordinates.
export function plot(canvas, data, line) {
  const ctx = canvas.getContext('2d')
  canvas.width = 1000
  canvas.height = 96 + data.length * 64
  ctx.fillStyle = '#f6f9fc'
  ctx.fillRect(0, 0, 1000, canvas.height)
  const ns = data.map((d) => Number(d.value)),
    lo = Math.min(...ns, 0),
    hi = Math.max(...ns, 0)
  const scale = (n) => 184 + (475 * (n - lo)) / (hi - lo || 1),
    zero = scale(0)
  ctx.strokeStyle = '#c9d6e3'
  ctx.lineWidth = 2
  ctx.beginPath()
  ctx.moveTo(zero, 28)
  ctx.lineTo(zero, canvas.height - 28)
  ctx.stroke()
  data.forEach((d, i) => {
    const y = 80 + i * 64,
      x = scale(ns[i])
    ctx.fillStyle = '#18334c'
    ctx.font = 'bold 30px sans-serif'
    ctx.textAlign = 'left'
    ctx.fillText(d.month, 24, y + 10, 146)
    ctx.textAlign = 'right'
    ctx.fillText(d.value, 972, y + 10, 286)
    ctx.fillStyle = ns[i] < 0 ? '#bd4b36' : '#16796c'
    ctx.strokeStyle = ctx.fillStyle
    if (!line) {
      ctx.fillRect(Math.min(zero, x), y - 16, Math.max(2, Math.abs(x - zero)), 32)
      return
    }
    if (i && d.key === data[i - 1].key + 1) {
      ctx.lineWidth = 5
      ctx.beginPath()
      ctx.moveTo(scale(ns[i - 1]), y - 64)
      ctx.lineTo(x, y)
      ctx.stroke()
    }
    ctx.beginPath()
    ctx.arc(x, y, 10, 0, Math.PI * 2)
    ctx.fill()
  })
}
export function xml(s) {
  return Array.from(String(s))
    .filter((c) => c.charCodeAt(0) >= 32 || '\r\n\t'.includes(c))
    .join('')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
}
const ns = 'http://schemas.openxmlformats.org/'
const rel = ns + 'officeDocument/2006/relationships'
function pkg(main, type, parts, overrides = '') {
  const files = {
    '[Content_Types].xml':
      '<Types xmlns="' +
      ns +
      'package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Default Extension="png" ContentType="image/png"/><Override PartName="/' +
      main +
      '" ContentType="application/vnd.openxmlformats-officedocument.' +
      type +
      '.main+xml"/>' +
      overrides +
      '</Types>',
    '_rels/.rels': relations('officeDocument', main),
    ...parts,
  }
  return zipSync(Object.fromEntries(Object.entries(files).map(([k, v]) => [k, typeof v === 'string' ? strToU8(v) : v])), { level: 4 })
}
function relations(type, target) {
  return (
    '<Relationships xmlns="' +
    ns +
    'package/2006/relationships"><Relationship Id="rId1" Type="' +
    rel +
    '/' +
    type +
    '" Target="' +
    target +
    '"/></Relationships>'
  )
}

export function workbook(rows) {
  const body = rows
    .map(
      (r, i) =>
        '<row r="' +
        (i + 1) +
        '">' +
        r
          .map((v, j) => {
            const addr = String.fromCharCode(65 + j) + (i + 1)
            return i && j === 1 && /^-?\d+\.\d+$/.test(v) && v.replace(/\D/g, '').length <= 15
              ? '<c r="' + addr + '"><v>' + v + '</v></c>'
              : '<c r="' + addr + '" t="inlineStr"><is><t xml:space="preserve">' + xml(v) + '</t></is></c>'
          })
          .join('') +
        '</row>',
    )
    .join('')
  const sheet = ns + 'spreadsheetml/2006/main'
  return pkg(
    'xl/workbook.xml',
    'spreadsheetml.sheet',
    {
      'xl/workbook.xml':
        '<workbook xmlns="' + sheet + '" xmlns:r="' + rel + '"><sheets><sheet name="Report" sheetId="1" r:id="rId1"/></sheets></workbook>',
      'xl/_rels/workbook.xml.rels': relations('worksheet', 'worksheets/sheet1.xml'),
      'xl/worksheets/sheet1.xml':
        '<worksheet xmlns="' +
        sheet +
        '"><cols><col min="1" max="4" width="26" customWidth="1"/></cols><sheetData>' +
        body +
        '</sheetData></worksheet>',
    },
    '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>',
  )
}

export function word(title, subtitle, rows, png, h) {
  const para = (text, size = 21, color = '21364B') =>
    '<w:p><w:pPr><w:spacing w:before="0" w:after="55"/></w:pPr><w:r><w:rPr><w:color w:val="' +
    color +
    '"/><w:sz w:val="' +
    size +
    '"/></w:rPr><w:t xml:space="preserve">' +
    xml(text) +
    '</w:t></w:r></w:p>'
  const cx = 4900000,
    cy = Math.round((cx * h) / 1000)
  const image =
    '<w:p><w:r><w:drawing><wp:inline><wp:extent cx="' +
    cx +
    '" cy="' +
    cy +
    '"/><wp:docPr id="1" name="Monthly chart"/><a:graphic><a:graphicData uri="' +
    ns +
    'drawingml/2006/picture"><pic:pic><pic:nvPicPr><pic:cNvPr id="0" name="chart.png"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="' +
    cx +
    '" cy="' +
    cy +
    '"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>'
  const table =
    '<w:tbl><w:tblPr><w:tblW w:type="pct" w:w="5000"/></w:tblPr><w:tblGrid>' +
    rows[0].map(() => '<w:gridCol w:w="2400"/>').join('') +
    '</w:tblGrid>' +
    rows
      .map(
        (r, i) =>
          '<w:tr>' +
          r
            .map((v) => '<w:tc><w:tcPr><w:shd w:fill="' + (i % 2 ? 'FFFFFF' : 'E7F4F1') + '"/></w:tcPr>' + para(v, 19) + '</w:tc>')
            .join('') +
          '</w:tr>',
      )
      .join('') +
    '</w:tbl>'
  return pkg('word/document.xml', 'wordprocessingml.document', {
    'word/document.xml':
      '<w:document xmlns:w="' +
      ns +
      'wordprocessingml/2006/main" xmlns:r="' +
      rel +
      '" xmlns:wp="' +
      ns +
      'drawingml/2006/wordprocessingDrawing" xmlns:a="' +
      ns +
      'drawingml/2006/main" xmlns:pic="' +
      ns +
      'drawingml/2006/picture"><w:body>' +
      para(title, 34, '116659') +
      para(subtitle) +
      image +
      table +
      '<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="900" w:bottom="900" w:left="1020" w:right="1020" w:header="300" w:footer="300" w:gutter="0"/></w:sectPr></w:body></w:document>',
    'word/_rels/document.xml.rels': relations('image', 'media/chart.png'),
    'word/media/chart.png': png,
  })
}
