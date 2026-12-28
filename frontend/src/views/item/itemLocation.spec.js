import { it, expect } from 'vitest'
import { hasFloor, placePath, groupLocations } from './itemLocation'
const room = { house_id: 1, house_name: 'A', room_name: 'Bedroom', floor: 0, furniture_name: 'Desk' }
it('keeps zero and basement floors, rejects incomplete locations', () => {
  expect(placePath(room)).toBe('A › 0F › Bedroom › Desk')
  expect(hasFloor({ ...room, floor: -1 })).toBe(true)
  for (const floor of [null, undefined, '', ' ', 'abc']) expect(hasFloor({ ...room, floor })).toBe(false)
})
it('groups by room across furniture without mixing houses or floors', () => {
  const groups = groupLocations([room, { ...room, furniture_name: 'Box' }, { ...room, floor: 2 }, { ...room, house_id: 2 }, {}], 'Unknown')
  expect(groups.map((g) => g.count)).toEqual([2, 1, 1, 1])
  expect(groups[0].label).toBe('A › 0F › Bedroom')
  expect(groups[3].label).toBe('Unknown')
})
