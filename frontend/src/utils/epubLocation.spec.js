import { describe, expect, it, vi } from 'vitest'
import { epubProgress, epubTarget } from './epubLocation'

describe('EPUB 跨端进度', () => {
  it('保留带 spine 标识和具体 DOM 层级的 Web 位置', async () => {
    const cfi = 'epubcfi(/6/10[chapter4]!/4/2/6/1:8)'
    expect(await epubTarget({}, cfi)).toBe(cfi)
  })

  it('章节和偏移转到对应文字节点，越界回到章首', async () => {
    const range = { setStart: vi.fn(), collapse: vi.fn() }
    const nodes = ['alpha', 'beta'].map((data) => ({ data, length: data.length }))
    const section = {
      load: vi.fn(),
      document: {
        createTreeWalker() {
          let i = 0
          return { nextNode: () => nodes[i++] }
        },
        createRange: () => range,
      },
      cfiFromRange: () => 'real-cfi',
    }
    const book = { load: vi.fn(), spine: { get: (i) => i === 3 && section } }
    expect(await epubTarget(book, 'epubcfi(/6/8!/4/1:6)')).toBe('real-cfi')
    expect(range.setStart).toHaveBeenCalledWith(nodes[1], 1)
    expect(await epubTarget(book, 'epubcfi(/6/8!/4/1:900)')).toBe(3)
  })

  it('兼容原生两种旧页码，无效位置退到百分比', async () => {
    const locations = { length: () => 10, cfiFromLocation: (page) => 'p' + page, cfiFromPercentage: (pct) => pct }
    const book = { locations }
    expect(await epubTarget(book, 'epub:4')).toBe('p4')
    expect(await epubTarget(book, '0')).toBe('p0')
    expect(await epubTarget(book, 'bad', 70)).toBe(0.7)
    expect(await epubTarget(book, 'bad')).toBeUndefined()
    expect(epubProgress(book, { percentage: 0.3 })).toBe(30)
    expect(epubProgress({ locations: { length: () => 0 }, spine: { length: 10 } }, { index: 2, percentage: 0 })).toBe(20)
  })
})
