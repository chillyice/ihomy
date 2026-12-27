// 家庭视频使用十进制主键。媒体库使用 32 个十六进制字符（也接受连字符形式的 GUID）。
// 先判断媒体库，避免把纯数字的 GUID 截成有精度损失的数值。
export function cinemaSource(itemId) {
  const id = String(itemId ?? '')
  if (/^(?:[a-f0-9]{32}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})$/i.test(id)) return 'media'
  if (/^[1-9]\d{0,18}$/.test(id) && (id.length < 19 || id <= '9223372036854775807')) return 'video'
  return null
}

const pieces = (s) =>
  String(s ?? '')
    .split(/[,，]/)
    .map((part) => part.trim())
    .filter(Boolean)

// 严格从后端按可见范围返回的列表中定位，不使用列表里可能已经过期的播放地址。
export function familyVideoDetail(videos, itemId) {
  if (cinemaSource(itemId) !== 'video') return null
  const video = videos.find((entry) => String(entry.id) === String(itemId))
  if (!video) return null
  const mediaType = ['movie', 'series'].includes(video.mediaType) ? video.mediaType : 'other'
  return {
    id: video.id,
    name: video.title,
    originalTitle: video.originalTitle,
    imageUrl: video.poster,
    year: video.year,
    mediaType,
    type: 'Video',
    isFamilyVideo: true,
    language: video.language,
    episodeCount: video.episodes,
    runtimeMinutes: video.duration,
    rating: video.rating,
    overview: video.intro,
    genres: pieces(video.genres),
    countries: pieces(video.region),
    directors: pieces(video.director),
    actors: pieces(video.actors).map((name) => ({ name })),
  }
}
