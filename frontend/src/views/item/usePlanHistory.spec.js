import { it, expect, vi } from 'vitest'
import { ref } from 'vue'
import { usePlanHistory } from './usePlanHistory'
const room = { type: 'room', id: 1, before: 'a', after: 'b' }
const furniture = { type: 'furn', id: 2, before: { x: 1 }, after: { x: 3 } }
it('undoes a room and its contents together, redoes and discards a branched future', async () => {
  const write = vi.fn()
  const h = usePlanHistory(ref(1), write, vi.fn())
  h.record([room])
  await h.record([furniture])
  await h.step(false)
  expect(write.mock.calls.slice(-2)).toEqual([
    ['room', 1, 'a'],
    ['furn', 2, { x: 1 }],
  ])
  expect(h.canUndo.value).toBe(false)
  await h.step(true)
  expect(write.mock.calls.slice(-2)).toEqual([
    ['room', 1, 'b'],
    ['furn', 2, { x: 3 }],
  ])
  await h.step(false)
  await h.record([room])
  expect(h.canRedo.value).toBe(false)
})
it('isolates floors even during a save', async () => {
  const key = ref(1)
  const h = usePlanHistory(key, vi.fn(), vi.fn())
  const saving = h.record([room])
  key.value = 2
  await saving
  expect(h.canUndo.value).toBe(false)
})
it('reloads and drops invalid history after a failed write', async () => {
  const reload = vi.fn()
  const h = usePlanHistory(ref(1), vi.fn().mockRejectedValue(new Error()), reload)
  expect(await h.record([room])).toBe(false)
  expect(reload).toHaveBeenCalledOnce()
  expect(h.busy.value).toBe(false)
  expect(h.canUndo.value).toBe(false)
})
