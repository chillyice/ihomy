import { describe, expect, it } from 'vitest'
import { canDeleteDiary, canEditDiary, diaryPhotos, photoPageCount } from './diary'
import { parseDoodle, strokeOpacity } from './doodle'

describe('日记跨端互通', () => {
  it('读取 iOS 附件和旧版列表，照片每四张分一页', () => {
    const photos = ['/files/files/202612/a.jpg', '/files/files/202612/b.PNG']
    expect(diaryPhotos(String.raw`["\/files\/files\/202612\/a.jpg","\/files\/files\/202612\/b.PNG"]`)).toEqual(photos)
    expect(diaryPhotos(photos.join(', '))).toEqual(photos)
    expect(
      diaryPhotos(['https://outside.invalid/a.png', '/files/../a.jpg', '/files/a.svg', '/files/%2e%2e/a.jpg', null, ...photos]),
    ).toEqual(photos)
    expect(diaryPhotos('["/files/b.png"')).toEqual([])
    expect([0, 1, 4, 5, 8, 9].map((n) => photoPageCount(Array(n)))).toEqual([0, 1, 1, 2, 2, 3])
  })
  it('作者可修改，家长可删除，普通成员和跨家庭分享对象没有写入口', () => {
    const entry = { authorId: '23' }
    expect(canEditDiary(entry, 23)).toBe(true)
    expect(canDeleteDiary(entry, 23, false)).toBe(true)
    expect(canEditDiary(entry, 12)).toBe(false)
    expect(canDeleteDiary(entry, 12, false)).toBe(false)
    expect(canDeleteDiary(entry, 12, true)).toBe(true)
    expect(canEditDiary({ ...entry, readOnly: true }, 23)).toBe(false)
    expect(canDeleteDiary({ ...entry, readOnly: true }, 12, true)).toBe(false)
    expect(canEditDiary({}, undefined)).toBe(false)
    expect(canDeleteDiary(null, 12, true)).toBe(false)
  })
  it('识别旧 iOS 百分数，保留 Web 原有比例和边缘坐标', () => {
    for (const a of [35, 0.35]) {
      const doc = JSON.stringify({
        v: 1,
        strokes: [
          {
            t: 'gel',
            a,
            pts: [
              [485, 3],
              [490, 525],
            ],
          },
        ],
      })
      expect(parseDoodle(doc)).toEqual([
        {
          t: 'gel',
          a: 0.35,
          pts: [
            [485, 3],
            [490, 525],
          ],
        },
      ])
    }
    expect(strokeOpacity(0)).toBe(0.02)
    expect(strokeOpacity(100)).toBe(1)
    expect(strokeOpacity(undefined)).toBe(1)
    expect(strokeOpacity(NaN)).toBe(1)
  })
})
