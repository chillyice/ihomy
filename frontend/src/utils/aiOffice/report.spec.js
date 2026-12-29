import { it, expect } from 'vitest'
import { unzipSync, strFromU8, strToU8 } from 'fflate'
import { csvTable, aggregate, word, workbook } from './report'
const sample = csvTable(strToU8('日期,金额,备注\n2026-01,100,"x,y"\n2026-01,200,x\n2026-01,-50,x\n2026-02,300,x\n2026-02,,x'))
it('preserves independent monthly views and source rows', () => {
  const calc = (refunds) => aggregate(sample, { date: 0, amount: 1, refunds })
  const a = calc(true),
    b = calc(false)
  expect(a.missing).toBe(1)
  expect(a.data[0].details.map((d) => d.line)).toEqual([2, 3, 4])
  expect(a.data.map((r) => [r.value, r.change])).toEqual([
    ['250.00', null],
    ['300.00', '20%'],
  ])
  expect(b.data[0].value).toBe('300.00')
  expect(b.data[1].change).toBe('0%')
  expect(b.excluded).toBe(1)
})
it('computes in cents and never bridges missing months', () => {
  const rows = csvTable(strToU8('date,amount\n2025-12,0\n2026-01,0.10\n2026-01,0.20\n2026-03,1\n2026-04,0.666'))
  const run = () => aggregate(rows, { date: 0, amount: 1, refunds: true })
  expect(run).toThrow('money')
  rows.rows.pop()
  expect(run().data.map((d) => d.change)).toEqual([null, null, null])
  expect(run().data[1].value).toBe('0.30')
})
it('packages a chart and treats spreadsheet expressions as strings', () => {
  const rows = [
    ['月份', '金额', '环比'],
    ['2026-02', '300.00', '=HYPERLINK("x")'],
  ]
  const png = Uint8Array.of(1, 2, 3)
  const doc = unzipSync(word('A&B', '分析', rows, png, 180))
  expect(strFromU8(doc['word/document.xml'])).toContain('A&amp;B')
  expect([...doc['word/media/chart.png']]).toEqual([...png])
  const sheet = strFromU8(unzipSync(workbook(rows))['xl/worksheets/sheet1.xml'])
  expect(sheet).not.toContain('<f>')
  expect(sheet).toContain('<v>300.00</v>')
})
