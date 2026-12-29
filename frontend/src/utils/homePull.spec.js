import { expect, it } from 'vitest'
import { opensMore } from './homePull'

it('首页上拉支持快甩，拒绝短拖、横滑和下拉', () => {
  expect(opensMore(56, 10, 420)).toBe(true)
  expect(opensMore(30, 2, 120)).toBe(true)
  expect(opensMore(30, 2, 350)).toBe(false)
  expect(opensMore(60, 55, 100)).toBe(false)
  expect(opensMore(-60, 0, 100)).toBe(false)
})
