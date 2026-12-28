import { it, expect, vi } from 'vitest'
import { ref } from 'vue'
import { usePlanHistory, planPayload } from './usePlanHistory'
const room = { type: 'room', id: 1, before: 'a', after: 'b' }
const furniture = { type: 'furn', id: 2, before: { x: 1 }, after: { x: 3 } }

it('serializes one atomic payload for the room and everything moved by the same pointer release', async () => {
  const write = vi.fn(planPayload)
  const h = usePlanHistory(ref('9:-1'), write, vi.fn())
  h.record([room])
  await h.record([furniture])
  expect(write).toHaveBeenCalledTimes(1)
  expect(write.mock.results[0].value).toEqual({ houseId: 9, floor: -1, rooms: [{ id: 1, geometry: 'b' }], furnitures: [{ id: 2, x: 3 }] })
  await h.step(false)
  expect(write.mock.results[1].value).toEqual({ houseId: 9, floor: -1, rooms: [{ id: 1, geometry: 'a' }], furnitures: [{ id: 2, x: 1 }] })
  expect(h.canUndo.value).toBe(false)
  await h.step(true)
  expect(write.mock.results[2].value).toEqual(write.mock.results[0].value)
  await h.step(false)
  await h.record([room])
  expect(h.canRedo.value).toBe(false)
})
it('captures the floor before releasing the batch even if the visible floor changes', async () => {
  const key = ref('1:0')
  const write = vi.fn(planPayload)
  const h = usePlanHistory(key, write, vi.fn())
  const saving = h.record([room])
  key.value = '2:1'
  await saving
  expect(write.mock.results[0].value).toMatchObject({ houseId: 1, floor: 0 })
  expect(h.canUndo.value).toBe(false)
})
it('does not send a stale second gesture after a failed request', async () => {
  const reload = vi.fn()
  const write = vi.fn().mockRejectedValue(new Error())
  const h = usePlanHistory(ref('1:1'), write, reload)
  const saving = h.record([room])
  await Promise.resolve()
  expect(h.record([furniture])).toBe(false)
  expect(await saving).toBe(false)
  expect(write).toHaveBeenCalledOnce()
  expect(reload).toHaveBeenCalledOnce()
  expect(h.busy.value).toBe(false)
  expect(h.canUndo.value).toBe(false)
})
it('refreshes after failed undo without offering redo against uncertain data', async () => {
  const reload = vi.fn()
  const write = vi.fn().mockResolvedValueOnce(null).mockRejectedValueOnce(new Error())
  const h = usePlanHistory(ref('1:1'), write, reload)
  await h.record([room])
  await h.step(false)
  expect(h.canUndo.value).toBe(false)
  expect(h.canRedo.value).toBe(false)
  expect(reload).toHaveBeenCalledOnce()
})
