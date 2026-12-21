// 只保留进度和随机批次号，不把照片、路径或名称写进会话存储。
const key = 'ihomy:photo-progress'
const uploading = new Set()
function batchId() {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('')
}
export function photoProgress(owner, receivedAt) {
  try {
    const record = JSON.parse(sessionStorage.getItem(key))
    if (owner && receivedAt && record?.owner === owner && record.receivedAt === receivedAt && Date.now() - receivedAt < 3600000)
      return record
  } catch {
    /* 隐私模式下仍可当次重试 */
  }
  return null
}
export function clearPhotoProgress(owner, receivedAt) {
  if (photoProgress(owner, receivedAt)) sessionStorage.removeItem(key)
}
function checkpoint(state) {
  try {
    sessionStorage.setItem(key, JSON.stringify(state))
  } catch {
    /* 进度仍保存在组件中 */
  }
}
export function photoBatch(owner, receivedAt, album, strip) {
  const old = photoProgress(owner, receivedAt)
  if (old && old.album === album && old.strip === strip) return old
  return { owner, receivedAt, album, strip, batch: batchId(), done: 0 }
}

// 只把解码后的像素写回新文件，不复制 EXIF、XMP、原始文件名或时间。
export async function withoutLocation(file, index) {
  if (!['image/jpeg', 'image/webp', 'image/png'].includes(file.type) || file.size > 48 * 1024 * 1024) throw new Error('device.format')
  if (file.type !== 'image/jpeg') {
    const bytes = new Uint8Array(await file.arrayBuffer())
    const chunk = new DataView(bytes.buffer)
    const png = file.type === 'image/png'
    for (let i = png ? 8 : 12; i + 8 <= bytes.length;) {
      const name = String.fromCharCode(...bytes.slice(i + (png ? 4 : 0), i + (png ? 8 : 4)))
      if (name === 'ANIM' || name === 'acTL') throw new Error('device.format')
      const size = chunk.getUint32(i + (png ? 0 : 4), !png)
      i += size + (png ? 12 : 8 + (size % 2))
    }
  }
  const url = URL.createObjectURL(file)
  const canvas = document.createElement('canvas')
  try {
    const image = new Image()
    image.src = url
    await image.decode()
    const w = image.naturalWidth,
      h = image.naturalHeight
    if (!w || !h || w * h > 16000000) throw new Error('device.format')
    canvas.width = w
    canvas.height = h
    canvas.getContext('2d').drawImage(image, 0, 0)
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, file.type, 0.94))
    if (!blob) throw new Error('device.format')
    return new File([blob], 'ihomy-' + (index + 1) + '.' + blob.type.split('/')[1], { type: blob.type })
  } catch {
    throw new Error('device.format')
  } finally {
    canvas.width = canvas.height = 0
    URL.revokeObjectURL(url)
  }
}

export async function uploadPhotos({ state, items, read, valid, upload, progress = () => {} }) {
  if (!items.length || items.length > 10) throw new Error('device.limit')
  if (uploading.has(state.batch)) throw new Error('device.failed')
  uploading.add(state.batch)
  function check() {
    if (!valid() || Date.now() - state.receivedAt >= 3600000) throw new Error('device.scope')
    if (navigator.onLine === false) throw new Error('device.offline')
  }
  try {
    check()
    checkpoint(state)
    for (let i = state.done; i < items.length; i++) {
      check()
      const original = await read(items[i])
      const photo = state.strip ? await withoutLocation(original, i) : original
      check()
      await upload(state.album, [photo], state.batch + '-' + i)
      if (!valid()) throw new Error('device.scope')
      state.done = i + 1
      checkpoint(state)
      progress(state.done)
    }
  } finally {
    uploading.delete(state.batch)
  }
}
