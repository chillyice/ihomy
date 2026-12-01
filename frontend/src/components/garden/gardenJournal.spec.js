import { expect, it } from 'vitest'
import { summarizeGarden } from './gardenJournal'

const pot = { venue: 'WINDOWSILL', ownerUid: 'me', mine: true, slotNo: 0, id: 8, cropCode: 'CATGRASS' }
const bed = { venue: 'BACKYARD', ownerUid: '', mine: true, slotNo: 0, id: 'preview-bed', cropCode: 'MINT' }

it('lists ripe plots before thirsty ones and preserves member and shared plot IDs', () => {
  const dry = { ...pot, thirsty: true }
  const ripe = { ...bed, harvestable: true, thirsty: true }
  const journal = summarizeGarden([dry, ripe])
  expect(journal.groups.map(({ key, plots }) => [key, plots.map((p) => p.id)])).toEqual([
    ['harvest', ['preview-bed']],
    ['water', [8]],
  ])
  expect(journal.growingCount).toBe(2)
})

it('only suggests places that this member can visit and tend', () => {
  const plots = [
    { ...pot, mine: false, ownerUid: 'someone' },
    { ...pot, mine: undefined },
    { ...bed, mine: false },
    { ...bed, ownerUid: 'someone' },
    { ...bed, venue: 'FARM' },
  ].map((p) => ({ ...p, harvestable: true }))
  expect(summarizeGarden(plots)).toEqual({ firstPot: undefined, growingCount: 0, groups: [] })
})

it('keeps the first personal pot as the return destination for empty and resting gardens', () => {
  const home = { ...pot, id: 'first', cropCode: null }
  const places = [{ ...bed, cropCode: null }, { ...pot, slotNo: 1, cropCode: null }, home]
  expect(summarizeGarden(places)).toEqual({ firstPot: home, growingCount: 0, groups: [] })
  expect(summarizeGarden([bed, pot])).toEqual({ firstPot: pot, growingCount: 2, groups: [] })
  expect(summarizeGarden([])).toEqual({ firstPot: undefined, growingCount: 0, groups: [] })
})

it('removes a watered crop from the list and moves it to harvest when a later snapshot ripens', () => {
  expect(summarizeGarden([{ ...pot, thirsty: true }]).groups[0].key).toBe('water')
  expect(summarizeGarden([{ ...pot, thirsty: false }]).groups).toEqual([])
  expect(summarizeGarden([{ ...pot, harvestable: true }]).groups[0].key).toBe('harvest')
  expect(summarizeGarden([{ ...pot, cropCode: null }]).growingCount).toBe(0)
})
