import { shareId } from './shareId'

// PhotoController 只给静态图创建记录，LivePhotoUtil 按同一请求中的文件名配对短片。
export function albumUploadPlan(files) {
  const images = new Map()
  const clips = new Set()
  let expected = 0
  for (const file of files) {
    if (!file || file.size === 0) return { error: 'album.uploadUnreadable' }
    const name = (file.name || '').split(/[\\/]/).pop().toLowerCase()
    const dot = name.lastIndexOf('.')
    const key = dot > 0 ? name.slice(0, dot) : name
    if (/^video\//i.test(file.type) || /\.(mov|mp4|m4v)$/.test(name)) {
      if (!key || clips.has(key)) return { error: 'album.uploadLivePair' }
      clips.add(key)
    } else {
      images.set(key, (images.get(key) || 0) + 1)
      expected++
    }
  }
  if (!expected || [...clips].some((key) => images.get(key) !== 1)) return { error: 'album.uploadLivePair' }
  return { expected }
}

// 仅供普通上传。带 shareId 的收件重试命中时，后端按约定可返回空数组。
export function confirmedAlbumPhotos(rows, albumId) {
  if (!Array.isArray(rows)) return 0
  return new Set(rows.filter((p) => p?.id > 0 && String(p.albumId) === String(albumId)).map((p) => String(p.id))).size
}

export function albumReadOnly(data, sharedLink, loggedIn) {
  return !loggedIn || !!sharedLink || !!data?.readOnly || !!data?.sharedFrom || !data?.album?.id
}

const visibilityOf = (album) => album?.visibility || (album?.type === 'private' ? 'PRIVATE' : 'PUBLIC')

export function publicAlbumPath(album) {
  if (visibilityOf(album) !== 'PUBLIC' || !/^[\w-]+$/.test(album?.shareToken || '')) return ''
  return '/album/shared/' + album.shareToken
}

// 收藏/移动、相册改可见性后，照片与相册的范围可能不同。公开接口的精简照片省略 visibility。
export function photoShareDestination(album, photo, sharedLink = false) {
  if (!(album?.id > 0) || !(photo?.id > 0) || (photo.albumId != null && String(photo.albumId) !== String(album.id))) return null
  if (!['PUBLIC', 'FAMILY', 'CIRCLE'].includes(visibilityOf(album)) || photo.visibility === 'PRIVATE') return null
  const path = publicAlbumPath(album)
  const query = '?p=' + shareId(photo.id)
  if (path && (photo.visibility === 'PUBLIC' || (sharedLink && photo.visibility == null))) {
    // 聊天消息持久保存，不能把设备临时签名作为封面传给接收者。
    const cover = /^\/files\/[^?#]+$/.test(photo.url) ? photo.url : ''
    return { path: path + query, public: true, cover }
  }
  return { path: '/album/' + album.id + query, public: false, cover: '' }
}
