import { itemArt } from './productionArt'
import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { referenceIcon } from './referenceIcon'

const directory = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const load = (name) => JSON.parse(readFileSync(new URL(name + '.json', directory), 'utf8'))

it('shows a queued duel target, group destination, crafted piece or service instead of a generic marker', () => {
  expect(referenceIcon({ code: 'HUNT_1', monster: 'HUNT_RABBIT' })).toEqual({ kind: 'monster', code: 'HUNT_RABBIT' })
  expect(referenceIcon({ code: 'HUNT_1' })).toEqual({ kind: 'place', code: 'HUNT_1' })
  expect(referenceIcon({ code: 'R_AR_BOW_AIM_25', skill: 'SMITH' })).toEqual({ kind: 'gear', code: 'R_AR_BOW_AIM_25' })
  expect(referenceIcon({ code: 'BOOK_HUNT_VOLLEY' })).toEqual({ kind: 'item', code: 'BOOK_HUNT_VOLLEY' })
  expect(referenceIcon({ code: 'ZONE_WOOD_T1', skill: 'WOOD' })).toEqual({ kind: 'place', code: 'ZONE_WOOD_T1' })
  expect(referenceIcon({ code: 518, skill: 'SALVAGE' })?.kind).toBe('image')
  expect(referenceIcon({ code: 'UNKNOWN' })).toBeNull()
})

it('has art for all point shop products, quest purchases and weekly rewards', () => {
  const { exchange, weekly } = load('quests')
  const rows = [...load('expeditions').shop, ...exchange.filter((row) => row.kind !== 'UPGRADE')]
  for (const { code, item } of rows) expect(referenceIcon({ code: item || code }), code).toBeTruthy()
  for (const { skill, item } of weekly.skills) {
    expect(referenceIcon({ code: skill })?.kind, skill).toBe('image')
    if (item) expect(referenceIcon({ code: item })?.kind, item).toBe('item')
  }
})

it('renders each wallet balance, chest and exchange pack with its own item art', () => {
  const codes = [
    'COIN',
    'EXPLORE_POINTS',
    'TASK_TOKEN',
    'QUEST_POINTS',
    'TICKETS',
    'SHELLS',
    ...load('expeditions')
      .shop.filter((row) => row.kind === 'CHEST')
      .map((row) => row.code),
    ...load('quests')
      .exchange.filter((row) => row.kind === 'PACK')
      .map((row) => row.code),
  ]
  const cells = new Set()
  for (const code of codes) {
    expect(referenceIcon({ code })).toEqual({ kind: 'item', code })
    const { src, position } = itemArt(code)
    cells.add(src + position)
  }
  expect(cells.size).toBe(12)
})
