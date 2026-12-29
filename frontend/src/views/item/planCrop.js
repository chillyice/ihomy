// 归一化的裁切框跟随当前页，输出使用整数像素边界。
const clamp = (v, lo, hi) => Math.max(lo, Math.min(v, hi))
export const fullPage = () => ({ x: 0, y: 0, w: 1, h: 1 })
export function cropWithin({ x, y, w, h }) {
  const width = clamp(w, 0.04, 1),
    height = clamp(h, 0.04, 1)
  return { x: clamp(x, 0, 1 - width), y: clamp(y, 0, 1 - height), w: width, h: height }
}
export const turnCrop = (b) => cropWithin({ x: 1 - b.y - b.h, y: b.x, w: b.h, h: b.w })
export function zoomCrop(b, factor, point = { x: b.x + b.w / 2, y: b.y + b.h / 2 }) {
  const w = clamp(b.w * factor, 0.04, 1),
    h = clamp(b.h * factor, 0.04, 1)
  return cropWithin({ x: point.x - ((point.x - b.x) * w) / b.w, y: point.y - ((point.y - b.y) * h) / b.h, w, h })
}
export function stretchCrop(b, handle, dx, dy) {
  if (!handle) return cropWithin({ ...b, x: b.x + dx, y: b.y + dy })
  const left = handle.includes('w'),
    top = handle.includes('n')
  const x = left ? clamp(b.x + dx, 0, b.x + b.w - 0.04) : b.x
  const y = top ? clamp(b.y + dy, 0, b.y + b.h - 0.04) : b.y
  const right = left ? b.x + b.w : clamp(b.x + b.w + dx, b.x + 0.04, 1)
  const bottom = top ? b.y + b.h : clamp(b.y + b.h + dy, b.y + 0.04, 1)
  return cropWithin({ x, y, w: right - x, h: bottom - y })
}
export function cropPixels(b, width, height) {
  const x = clamp(Math.round(b.x * width), 0, width - 1),
    y = clamp(Math.round(b.y * height), 0, height - 1)
  return {
    x,
    y,
    w: clamp(Math.round((b.x + b.w) * width) - x, 1, width - x),
    h: clamp(Math.round((b.y + b.h) * height) - y, 1, height - y),
  }
}
export async function clipPage(blob, box) {
  if (box.w === 1 && box.h === 1) return blob
  const bitmap = await createImageBitmap(blob)
  const canvas = document.createElement('canvas')
  try {
    const { x, y, w, h } = cropPixels(box, bitmap.width, bitmap.height)
    canvas.width = w
    canvas.height = h
    canvas.getContext('2d').drawImage(bitmap, x, y, w, h, 0, 0, w, h)
    const result = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'))
    if (!result || result.size > 30 * 1024 * 1024) throw Error('crop')
    return result
  } finally {
    bitmap.close()
    canvas.width = canvas.height = 0
  }
}
