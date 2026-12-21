import { it, expect, vi, beforeEach, afterEach } from 'vitest'
import { photoBatch, photoProgress, withoutLocation, uploadPhotos, clearPhotoProgress } from './sharePhotos'
beforeEach(() => {
  const cache = new Map()
  vi.stubGlobal('sessionStorage', { getItem: (k) => cache.get(k), setItem: (k, v) => cache.set(k, v), removeItem: (k) => cache.delete(k) })
  vi.stubGlobal('navigator', { onLine: true })
})
afterEach(() => vi.unstubAllGlobals())
function batch() {
  return {
    state: photoBatch('1:1', Date.now(), 12, false),
    items: ['first', 'second'],
    read: async (f) => f,
    valid: () => true,
    upload: vi.fn(),
  }
}
it('resumes only unacknowledged files using the same receipt after an ambiguous failure', async () => {
  const b = batch()
  b.upload.mockResolvedValueOnce([]).mockRejectedValueOnce(new Error('offline'))
  await expect(uploadPhotos(b)).rejects.toThrow('offline')
  expect(photoProgress('1:2', b.state.receivedAt)).toBeNull()
  const state = photoBatch('1:1', b.state.receivedAt, 12, false)
  expect(state.done).toBe(1)
  await uploadPhotos({ ...b, state })
  expect(b.upload).toHaveBeenCalledTimes(3)
  expect(b.upload.mock.calls[2]).toEqual(b.upload.mock.calls[1])
  clearPhotoProgress('1:1', state.receivedAt)
  expect(photoProgress('1:1', state.receivedAt)).toBeNull()
})
it('blocks double submit', async () => {
  const b = batch()
  const pending = uploadPhotos(b)
  await expect(uploadPhotos(b)).rejects.toThrow('device.failed')
  await pending
  expect(b.upload).toHaveBeenCalledTimes(2)
})
it('does not send files when offline or when owner changes during read', async () => {
  const b = batch()
  navigator.onLine = false
  await expect(uploadPhotos(b)).rejects.toThrow('device.offline')
  navigator.onLine = true
  b.read = () => {
    b.valid = () => false
  }
  await expect(uploadPhotos({ ...b, valid: () => b.valid() })).rejects.toThrow('device.scope')
  expect(b.upload).not.toHaveBeenCalled()
})
it('never silently sends originals for unsupported formats or animations', async () => {
  await expect(withoutLocation(new File(['gif'], 'image.gif', { type: 'image/gif' }), 0)).rejects.toThrow('device.format')
  await expect(withoutLocation(new File(['123456789012ANIM1234'], 'a.webp', { type: 'image/webp' }), 0)).rejects.toThrow('device.format')
})
