import { describe, expect, it, vi } from 'vitest'
import { albumReadOnly, albumUploadPlan, confirmedAlbumPhotos, photoShareDestination, publicAlbumPath } from './albumPhotos'
import { shareId } from './shareId'
import { buildCardPayload } from './chatMsg'

const image = { name: 'IMG_1234.HEIC', type: 'image/heic', size: 212 }
const video = { name: 'img_1234.mov', type: '', size: 55 }
const album = { id: 8, visibility: 'PUBLIC', shareToken: 'my_token' }
const photo = { id: 16, albumId: 8, visibility: 'PUBLIC', url: '/files/test.jpg' }

describe('相册普通上传', () => {
  it('同批实况短片按文件名匹配，只计静态图', () => {
    expect(albumUploadPlan([video, image, { name: 'other.jpg' }])).toEqual({ expected: 2 })
    expect(albumUploadPlan([image, { ...video, name: 'dir\\IMG_1234.M4V' }])).toEqual({ expected: 1 })
    expect(albumUploadPlan([image, { ...video, name: 'img_1234.any', type: 'VIDEO/quicktime' }])).toEqual({ expected: 1 })
    expect(albumUploadPlan([image, image])).toEqual({ expected: 2 })
  })

  it('空文件、未配对及重名实况都在上传前停止', () => {
    expect(albumUploadPlan([{ ...image, size: 0 }]).error).toBe('album.uploadUnreadable')
    for (const files of [[video], [image, { name: 'other.mp4' }], [image, video, video], [image, image, video]]) {
      expect(albumUploadPlan(files).error).toBe('album.uploadLivePair')
    }
  })

  it('确认目标相册写入的独立照片，不把空数组或其他相册记录计作成功', () => {
    expect(confirmedAlbumPhotos([photo], '8')).toBe(1)
    expect(confirmedAlbumPhotos([], 8)).toBe(0)
    expect(confirmedAlbumPhotos(null, 8)).toBe(0)
    expect(confirmedAlbumPhotos([photo, photo, { ...photo, albumId: 7 }, { albumId: 8 }], 8)).toBe(1)
  })
})

describe('相册分享和只读门禁', () => {
  it('公开链接只读，即使当前登录者是家长且响应省略 readOnly', () => {
    expect(albumReadOnly({ album }, 'token', true)).toBe(true)
    expect(albumReadOnly({ album }, '', false)).toBe(true)
    expect(albumReadOnly({ album, sharedFrom: {} }, '', true)).toBe(true)
    expect(albumReadOnly({ album, readOnly: true }, '', true)).toBe(true)
    expect(albumReadOnly({ album }, '', true)).toBe(false)
  })

  it('公开路径只用于公开照片及公开分享页精简记录，聊天不存临时签名', () => {
    const path = '/album/shared/my_token?p=' + shareId(photo.id)
    const target = photoShareDestination(album, photo)
    expect(buildCardPayload({ objType: 'PHOTO', objId: photo.id, url: target.path })?.url).toBe(path)
    expect(photoShareDestination(album, photo)).toEqual({ path, public: true, cover: photo.url })
    const shared = { id: 16, url: '/api/storage/file-signed?test' }
    expect(photoShareDestination(album, shared, true)).toEqual({ path, public: true, cover: '' })
    expect(photoShareDestination(album, shared)?.public).toBe(false)
    expect(photoShareDestination(album, { ...photo, url: '/files/a?sign=test' }).cover).toBe('')
  })

  it('非公开相册或移入的家庭照片只生成鉴权路径，私人照片不生成链接', () => {
    const target = { path: '/album/8?p=' + shareId(photo.id), public: false, cover: '' }
    for (const visibility of ['FAMILY', 'CIRCLE']) {
      expect(publicAlbumPath({ ...album, visibility })).toBe('')
      expect(photoShareDestination({ ...album, visibility }, photo)).toEqual(target)
      expect(photoShareDestination(album, { ...photo, visibility })).toEqual(target)
    }
    expect(photoShareDestination({ ...album, visibility: 'PRIVATE' }, photo)).toBeNull()
    expect(photoShareDestination(album, { ...photo, visibility: 'PRIVATE' })).toBeNull()
    expect(photoShareDestination(album, { ...photo, albumId: 11 })).toBeNull()
    expect(publicAlbumPath({ ...album, shareToken: 'bad/path' })).toBe('')
  })
})

const cameraApi = vi.hoisted(() => ({ list: vi.fn(), create: vi.fn(), upload: vi.fn() }))
vi.mock('@/api', () => ({ albumApi: cameraApi, photoApi: cameraApi }))
vi.mock('@/utils/platform', () => ({ isNativeApp: () => true }))
vi.mock('@/native/camera', () => ({ cameraAvailable: async () => true, capturePhoto: async () => image }))

describe('随手拍', () => {
  it('跳过同名设备映射、空响应和其他相册记录', async () => {
    const { quickCapture, resetQuickAlbumCache } = await import('./quickCapture')
    resetQuickAlbumCache()
    cameraApi.list.mockResolvedValue([
      { id: 3, name: '随手拍', sourceDeviceId: 7 },
      { id: 8, name: '随手拍' },
    ])
    cameraApi.upload
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([{ ...photo, albumId: 3 }])
      .mockResolvedValueOnce([photo])
    await expect(quickCapture('随手拍')).rejects.toThrow()
    await expect(quickCapture('随手拍')).rejects.toThrow()
    await expect(quickCapture('随手拍')).resolves.toEqual({ skipped: false, albumId: 8 })
    expect(cameraApi.upload).toHaveBeenCalledWith(8, [image])
  })

  it('切换会话后不使用旧查询创建相册或污染缓存', async () => {
    const { ensureQuickAlbum, resetQuickAlbumCache } = await import('./quickCapture')
    resetQuickAlbumCache()
    let finish
    cameraApi.list.mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    const stale = ensureQuickAlbum('随手拍')
    resetQuickAlbumCache()
    cameraApi.list.mockResolvedValueOnce([{ id: 12, name: '随手拍' }])
    await expect(ensureQuickAlbum('随手拍')).resolves.toBe(12)
    finish([])
    await expect(stale).resolves.toBeNull()
    await expect(ensureQuickAlbum('随手拍')).resolves.toBe(12)
    expect(cameraApi.create).not.toHaveBeenCalled()
  })
})
