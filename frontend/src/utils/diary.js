/**
 * 日记纸张排版共享常量与工具:编辑页(DiaryEdit)与翻书页(DiaryBook)必须使用同一套度量,
 * 否则编辑时的分页线与查看时的信纸分页会对不上。
 * 注意:measureDiaryLines 的离屏测量样式必须与 .paper-textarea / .page-text 的 CSS 保持一致
 * (字体/字号/行高/宽度 448px/word-break/white-space)。
 */
export const LINE_H = 28
export const LINES_PER_PAGE = 18
export const PAGE_H = LINE_H * LINES_PER_PAGE
export const CONTENT_W = 28 * 16
export const PAPER_W = 28 * 16 + 24 * 2 // 信纸总宽 496px(= 448 内容 + 24*2 边距)
export const PAPER_TEXT_FONT = "'Cascadia Mono', 'Consolas', 'Courier New', monospace"

// 新客户端存 JSON，兼容早期逗号分隔的站内照片。日记内容不能控制对外站的请求。
export function diaryPhotos(value) {
  let paths = value
  if (typeof value === 'string') {
    const raw = value.trim()
    try {
      paths = raw.startsWith('[') ? JSON.parse(raw) : raw.split(',')
    } catch {
      return []
    }
  }
  if (!Array.isArray(paths)) return []
  return paths
    .filter((path) => typeof path === 'string')
    .map((path) => path.trim())
    .filter(
      (path) =>
        path.startsWith('/files/') &&
        !/[\\?#%\p{Cc}]/u.test(path) &&
        path
          .slice(1)
          .split('/')
          .every((part) => part && part !== '.' && part !== '..') &&
        /\.(?:jpe?g|png|webp|gif|bmp|heic|heif|avif)$/i.test(path),
    )
}

export const photoPageCount = (paths) => Math.ceil(paths.length / 4)

// 与 DiaryService.update/delete 的作者与家庭归属判断一致，最终准入仍由后端裁决。
export function canEditDiary(entry, userId) {
  return !!entry && !entry.readOnly && entry.authorId != null && userId != null && String(entry.authorId) === String(userId)
}

export function canDeleteDiary(entry, userId, owner) {
  return !!entry && !entry.readOnly && userId != null && (!!owner || canEditDiary(entry, userId))
}

export const MOODS = [
  { icon: '😊', label: '开心' },
  { icon: '😌', label: '平静' },
  { icon: '😢', label: '难过' },
  { icon: '😡', label: '生气' },
  { icon: '😰', label: '焦虑' },
  { icon: '🥰', label: '温馨' },
  { icon: '😴', label: '疲倦' },
  { icon: '🤔', label: '思考' },
  { icon: '🥳', label: '兴奋' },
  { icon: '😎', label: '得意' },
  { icon: '🥺', label: '感动' },
  { icon: '😔', label: '失落' },
]
export const WEATHERS = [
  { icon: '☀️', label: '晴' },
  { icon: '⛅', label: '多云' },
  { icon: '☁️', label: '阴' },
  { icon: '🌧️', label: '雨' },
  { icon: '⛈️', label: '雷雨' },
  { icon: '❄️', label: '雪' },
  { icon: '🌫️', label: '雾' },
  { icon: '🌪️', label: '大风' },
]

export const moodLabel = (icon) => MOODS.find((m) => m.icon === icon)?.label || '心情'
export const weatherLabel = (icon) => WEATHERS.find((w) => w.icon === icon)?.label || '天气'

/**
 * 测量一段日记文本在信纸宽度下占多少行(共享单个离屏 DOM,一次性触发逐条布局测量)。
 * ponytail: O(条数) 次强制布局,家庭规模(几百篇)可接受;超大数据量再换 canvas 测宽分页。
 */
export function measureDiaryLines(text) {
  let el = document.getElementById('diary-line-measurer')
  if (!el) {
    el = document.createElement('div')
    el.id = 'diary-line-measurer'
    el.style.cssText = `position:fixed;left:-9999px;top:0;visibility:hidden;pointer-events:none;width:${CONTENT_W}px;font-family:${PAPER_TEXT_FONT};font-size:16px;line-height:${LINE_H}px;word-break:break-all;white-space:pre-wrap;margin:0;padding:0;`
    document.body.appendChild(el)
  }
  el.textContent = text || ' '
  const lines = Math.max(1, Math.ceil(el.getBoundingClientRect().height / LINE_H))
  el.textContent = ''
  return lines
}
