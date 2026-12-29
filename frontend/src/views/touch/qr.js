// Keep both codecs off the initial route. Never send a card URL or a photo to a QR service.
export async function makeQr(url) {
  const { default: qrcode } = await import('qrcode-generator')
  const qr = qrcode(0, 'M')
  qr.addData(url, 'Byte')
  qr.make()
  const count = qr.getModuleCount()
  const canvas = document.createElement('canvas')
  const size = 12,
    quiet = 4
  canvas.width = canvas.height = (count + quiet * 2) * size
  const ctx = canvas.getContext('2d')
  ctx.fillStyle = '#fff'
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.fillStyle = '#101e25'
  for (let y = 0; y < count; y++)
    for (let x = 0; x < count; x++) {
      if (qr.isDark(y, x)) ctx.fillRect((x + quiet) * size, (y + quiet) * size, size, size)
    }
  return canvas.toDataURL('image/png')
}

export async function decodeQr(file) {
  if (!file?.type.startsWith('image/') || file.size > 20 * 1024 * 1024) return null
  const img = new Image()
  const src = URL.createObjectURL(file)
  try {
    img.src = src
    const [{ default: jsQR }] = await Promise.all([import('jsqr'), img.decode()])
    const canvas = document.createElement('canvas')
    const ratio = Math.min(1, 1920 / Math.max(img.naturalWidth, img.naturalHeight))
    const w = (canvas.width = Math.max(1, Math.round(img.naturalWidth * ratio)))
    const h = (canvas.height = Math.max(1, Math.round(img.naturalHeight * ratio)))
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    ctx.drawImage(img, 0, 0, w, h)
    return jsQR(ctx.getImageData(0, 0, w, h).data, w, h)?.data ?? null
  } finally {
    URL.revokeObjectURL(src)
  }
}
