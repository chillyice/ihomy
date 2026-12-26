// 原生阅读器记录章节内字符数，epub.js 需要 DOM 文本节点的 CFI。
export async function epubTarget(book, raw, progress) {
  const value = String(raw ?? '').trim()
  const native = /^epubcfi\(\/6\/(\d+)!\/4\/1:(\d+)\)$/.exec(value)
  const legacy = /^(?:epub:)?(\d+)$/i.exec(value)
  if (native) {
    const index = Number(native[1]) / 2 - 1
    const section = Number.isSafeInteger(index) && index >= 0 ? book.spine.get(index) : null
    if (section) {
      let remaining = Number(native[2])
      if (remaining === 0) return index
      try {
        await section.load(book.load.bind(book))
        const doc = section.document
        const walker = doc.createTreeWalker(doc.body, 4)
        let node
        while ((node = walker.nextNode())) {
          if (!node.data.trim()) continue
          if (remaining <= node.length) {
            const range = doc.createRange()
            range.setStart(node, remaining)
            range.collapse(true)
            return section.cfiFromRange(range)
          }
          remaining -= node.length
        }
      } catch {
        // 某些旧书无法得到正文 Range，仍可回到对应章。
      }
      return index
    }
  } else if (/^epubcfi\(\/\d+\/\d+(?:\[[^\]]*\])?!.+\)$/.test(value)) {
    return value
  }
  // 旧设备留下的是从 0 开始的 3000 字页码，仅在迁移时生成全书位置。
  const hasProgress = Number.isFinite(progress) && progress >= 0 && progress <= 100
  if (!legacy && !hasProgress) return undefined
  const locations = book.locations
  if (!locations.length()) await locations.generate(3000)
  const length = locations.length()
  if (!length) return undefined
  if (legacy && Number(legacy[1]) < length) return locations.cfiFromLocation(Number(legacy[1]))
  return hasProgress ? locations.cfiFromPercentage(progress / 100) : undefined
}

export function epubProgress(book, location) {
  if (book.locations.length() && Number.isFinite(location.percentage)) return Math.round(location.percentage * 100)
  const total = book.spine.length
  if (!total || !Number.isInteger(location.index)) return undefined
  const { page, total: count } = location.displayed || {}
  const fraction = count && page ? (page - 1) / count : 0
  return Math.min(100, Math.round(((location.index + fraction) / total) * 100))
}
