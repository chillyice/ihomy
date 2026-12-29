import { describe, expect, it } from 'vitest'
import { strToU8, zipSync } from 'fflate'
import { editText, inspect } from './office'

describe('office file bounds and references', () => {
  it('preserves line numbers, the original UTF-8 BOM, and mixed line endings', async () => {
    const source = strToU8('\ufefffirst\r\n\r\nthird\n')
    const doc = await inspect(source, 'md')
    expect(doc.items.map((x) => x.tag)).toEqual(['L1', 'L3'])
    expect(editText(source, [{ id: '2', before: 'third', after: 'last' }])).toEqual(strToU8('\ufefffirst\r\n\r\nlast\n'))
    expect(source).toEqual(strToU8('\ufefffirst\r\n\r\nthird\n'))
    expect(() => editText(source, [{ id: '2', before: 'wrong', after: 'x' }])).toThrow('conflict')
  })
  it('keeps spreadsheet expressions as input data only', async () => {
    const { tables } = await inspect(strToU8('date,amount,memo\n2026-01,10,=1+2'), 'csv')
    expect(tables[0].rows[0].cells[2]).toBe('=1+2')
  })
  it('rejects suspicious packages before reading XML', async () => {
    for (const key of [
      '../doc.xml',
      'word/vbaProject.bin',
      'xl/externalLinks/link.xml',
      'word/embeddings/file.docx',
      'word/activeX/control.xml',
    ]) {
      const bytes = zipSync({ [key]: strToU8('sample') })
      await expect(inspect(bytes, 'docx')).rejects.toThrow('unsafe')
    }
  })
  it('limits decompressed data and entry counts', async () => {
    await expect(inspect(zipSync({ 'word/document.xml': new Uint8Array(100000) }), 'docx')).rejects.toThrow('limit')
    const many = Object.fromEntries(Array.from({ length: 351 }, (_, i) => ['part' + i, strToU8('x')]))
    await expect(inspect(zipSync(many), 'xlsx')).rejects.toThrow('limit')
  })
  it('rejects binary text, bogus PDFs and unsupported formats', async () => {
    for (const [text, ext] of [
      ['Hello\0file', 'txt'],
      ['not PDF', 'pdf'],
      ['other', 'docm'],
    ]) {
      await expect(inspect(strToU8(text), ext)).rejects.toThrow()
    }
  })
})
