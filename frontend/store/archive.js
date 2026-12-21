import { Capacitor } from '@capacitor/core'
import { Directory, Filesystem } from '@capacitor/filesystem'
import { Share } from '@capacitor/share'
import { ensureFreshToken } from '@/api/request'
import { useUserStore } from './session'

function encode(bytes) {
  let binary = ''
  for (let i = 0; i < bytes.length; i += 8192) binary += String.fromCharCode(...bytes.subarray(i, i + 8192))
  return btoa(binary)
}

export async function exportArchive(password) {
  const user = useUserStore()
  await ensureFreshToken()
  if (!user.token) throw new Error('login')
  const response = await fetch((import.meta.env.VITE_API_BASE || '/api') + '/store/export', {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + user.token, 'Content-Type': 'application/json' },
    body: JSON.stringify({ password }),
    cache: 'no-store',
    redirect: 'error',
  })
  if (!response.ok || !response.headers.get('content-type')?.includes('application/zip')) throw new Error('export')
  const path = 'ihomy-' + Date.now() + '.zip'
  if (Capacitor.getPlatform() !== 'ios') {
    const link = document.createElement('a')
    link.href = URL.createObjectURL(await response.blob())
    link.download = path
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 60000)
    return
  }
  const file = { path, directory: Directory.Cache }
  const reader = response.body.getReader()
  let uri
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      const data = encode(value)
      if (!uri) uri = (await Filesystem.writeFile({ ...file, data })).uri
      else await Filesystem.appendFile({ ...file, data })
    }
    if (!uri) throw new Error('empty')
    await Share.share({ files: [uri] })
  } finally {
    reader.releaseLock()
    if (uri) await Filesystem.deleteFile(file)
  }
}
