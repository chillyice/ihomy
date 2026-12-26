import { describe, expect, it } from 'vitest'
import { cinemaSource, familyVideoDetail } from './cinemaDetail'

describe('放映厅作品深链', () => {
  it('按服务端接受的格式分流，纯数字媒体 GUID 不会被当成视频主键', () => {
    for (const id of ['73001', '9223372036854775807']) expect(cinemaSource(id)).toBe('video')
    for (const id of ['12345678901234567890123456789012', '01234567-89ab-cdef-0123-456789ABCDEF']) {
      expect(cinemaSource(id)).toBe('media')
    }
    for (const id of ['', '0', '-1', '+1', '01', '3.2', '12/x', 'name', '9223372036854775808']) {
      expect(cinemaSource(id)).toBeNull()
    }
  })

  it('只展示可见列表中的条目，播放时另取地址，剧集视频不调用媒体库分季接口', () => {
    const list = [{ id: 7, title: '散步', genres: '日常， 家庭', actors: '甲,乙', videoUrl: 'expired', mediaType: 'series', episodes: 3 }]
    expect(familyVideoDetail(list, '8')).toBeNull()
    const detail = familyVideoDetail(list, '7')
    expect(detail).toMatchObject({
      name: '散步',
      type: 'Video',
      episodeCount: 3,
      genres: ['日常', '家庭'],
      actors: [{ name: '甲' }, { name: '乙' }],
    })
    expect(detail).not.toHaveProperty('videoUrl')
    expect(detail).not.toHaveProperty('episodes')
  })
})
