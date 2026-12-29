import { it, expect, vi } from 'vitest'
import { familyPlayback, mergePositions } from './familyPlayback'
it('limits and filters positions without persisting playback URLs or names', () => {
  const rows = Array.from({ length: 60 }, (_, i) => ({ key: '1.' + i, seconds: i, at: i, url: '/files/demo' }))
  expect(mergePositions([null, { key: 'x', at: 10, seconds: 10 }, ...rows])).toHaveLength(40)
  expect(mergePositions(rows)[0]).toEqual({ key: '1.59', seconds: 59, at: 59 })
})
it('restores another device’s saved position and clears finished films', async () => {
  const data = {}
  const api = { all: async () => data, save: vi.fn(async (k, v) => (data[k] = v)) }
  const options = { api, current: () => true, family: 9, id: 41 }
  const first = familyPlayback(options)
  const el = { duration: 90, currentTime: 0 }
  first.restore(el)
  el.currentTime = 12
  first.track(el)
  expect(api.save).not.toHaveBeenCalled()
  await first.track(el, true)
  const second = familyPlayback(options)
  await second.load()
  el.currentTime = 0
  second.restore(el)
  expect(el.currentTime).toBe(12)
  const foreign = { duration: 90, currentTime: 0 }
  const other = familyPlayback({ ...options, family: 8 })
  await other.load()
  other.restore(foreign)
  expect(foreign.currentTime).toBe(0)
  await second.track({ ...el, ended: true }, true)
  const last = familyPlayback(options)
  await last.load()
  last.restore(foreign)
  expect(foreign.currentTime).toBe(0)
})
it('does not save a position after leaving the account', async () => {
  const api = { all: async () => ({}), save: vi.fn() }
  let same = true
  const f = familyPlayback({ api, current: () => same, family: 1, id: 2 })
  f.restore({ duration: 20 })
  const write = f.track({ duration: 20, currentTime: 15 }, true)
  same = false
  await write
  expect(api.save).not.toHaveBeenCalled()
})
