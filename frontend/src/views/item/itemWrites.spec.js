import { it, expect, vi } from 'vitest'
import { effectScope, ref } from 'vue'
import { followsPlanRevision, usePlanHistory } from './usePlanHistory'
import { trySave, requestId, versionedPayload } from './itemWrites'
vi.mock('@/api', () => ({ itemApi: {} }))
it('freezes the request including separate source and destination versions', () => {
  const items = [{ id: 9, roomId: 80 }]
  const payload = versionedPayload(
    'locations',
    { items, expectedPlanVersions: { 4: 11 } },
    3,
    [
      { id: 3, planVersion: 7 },
      { id: 4, planVersion: 12 },
    ],
    { planVersion: 8 },
    requestId(),
  )
  items[0].roomId = 88
  expect(payload.items[0].roomId).toBe(80)
  expect(payload.expectedPlanVersions).toEqual({ 3: 8, 4: 11 })
  expect(payload.requestId).toMatch(/^[a-f0-9-]{36}$/)
})
it('recovers a lost response from the receipt, never recreating the object', async () => {
  const send = vi.fn().mockRejectedValue(Error('lost'))
  const check = vi.fn().mockResolvedValue({ resultId: 13, status: 'SAVED' })
  expect(await trySave(send, check)).toEqual({ data: { id: 13 }, recovered: true })
  expect(send).toHaveBeenCalledTimes(1)
  expect(check).toHaveBeenCalledTimes(1)
})
it('keeps unresolved network writes separate from business rejections', async () => {
  const none = vi.fn().mockRejectedValue({ code: 404 })
  expect(await trySave(() => Promise.reject(Error()), none)).toEqual({ unknown: true })
  for (const code of [400, 403, 404, 409, 40322]) await expect(trySave(() => Promise.reject({ code }), none)).rejects.toEqual({ code })
  expect(none).toHaveBeenCalledTimes(1)
})

it('does not retry a server-side rollback as a lost response', async () => {
  const check = vi.fn()
  await expect(trySave(() => Promise.reject({ code: 500, message: 'rolled back' }), check)).rejects.toMatchObject({ code: 500 })
  expect(check).not.toHaveBeenCalled()
  await expect(
    trySave(
      () => Promise.reject(Error()),
      () => Promise.reject({ code: 403 }),
    ),
  ).rejects.toMatchObject({ code: 403 })
})

it('sends only the affected versions, independently of catalogue size', () => {
  const homes = Array.from({ length: 501 }, (_, n) => ({ id: n + 1, planVersion: n }))
  const params = versionedPayload('updateRoom', { houseId: 267 }, 1, homes, { planVersion: 99 }, requestId())
  expect(params.expectedPlanVersions).toEqual({ 267: 266 })
  expect(params.expectedPlanVersion).toBe(266)
  const batch = versionedPayload(
    'locations',
    { items: [], expectedPlanVersions: { 4: 11, 502: 17 } },
    1,
    homes,
    { planVersion: 99 },
    requestId(),
    null,
  )
  expect(batch.expectedPlanVersions).toEqual({ 4: 11, 502: 17 })
  expect(batch.expectedPlanVersion).toBeUndefined()
})

it('requires a single confirmed plan revision, including safe and lossless 64-bit values', () => {
  expect(followsPlanRevision(0, 1)).toBe(true)
  expect(followsPlanRevision('9007199254740996', '9007199254740997')).toBe(true)
  for (const [a, b] of [
    [null, 1],
    [1, null],
    [1, 1],
    [1, 3],
    [3, 2],
    ['bad', 1],
    [0.2, 1.2],
    [Number.MAX_SAFE_INTEGER, Number.MAX_SAFE_INTEGER + 1],
  ]) {
    expect(followsPlanRevision(a, b)).toBe(false)
  }
})

it('clears both branches if someone else saves before the readback', async () => {
  const scope = effectScope()
  try {
    let v = 8,
      increment = 1
    const write = vi.fn(async () => {
      v += increment
    })
    const h = scope.run(() => usePlanHistory(ref('2:0'), write, vi.fn(), () => v))
    const entry = [{ type: 'room', id: 1, before: 'a', after: 'b' }]
    await h.record(entry)
    await h.step(false)
    expect(h.canRedo.value).toBe(true)
    increment = 2
    await h.step(true)
    expect(h.canUndo.value).toBe(false)
    expect(h.canRedo.value).toBe(false)
    expect(h.step(false)).toBe(false)
    expect(write).toHaveBeenCalledTimes(3)
  } finally {
    scope.stop()
  }
})
