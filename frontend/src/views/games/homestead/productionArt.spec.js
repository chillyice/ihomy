import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { itemArt } from './productionArt'

it('provides illustrated icons for every production material, intermediate and finished item', () => {
  const catalog = JSON.parse(
    readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/production-v2.json', import.meta.url), 'utf8'),
  )
  const practice = JSON.parse(
    readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/practice.json', import.meta.url), 'utf8'),
  )
  for (const code of [
    ...practice.items.map((row) => row.code),
    ...catalog.materials.map((row) => row.item),
    ...catalog.items.map((row) => row.code),
    'STAR_TRAVEL_LOG',
    'STAR_FERRY_MAP',
    'ESSENCE_STARGAZING',
    'ESSENCE_GEMCUTTING',
  ]) {
    expect(itemArt(code)?.src, code).toBeTruthy()
  }
  expect(itemArt(14)).toBeUndefined()
})

it('distinguishes all six field supplies and all three observation logs in the camp', () => {
  const cells = new Set()
  for (const skill of ['WOOD', 'STONE', 'RANCH', 'FORAGE', 'FISHING', 'FARM']) {
    const art = itemArt(`P2_${skill}_T1_FIELD_ITEM`)
    expect(art).toEqual(itemArt(`P2_${skill}_T9_FIELD_ITEM`))
    cells.add(art.src + art.position)
  }
  for (const kind of ['WILD', 'CRAFT', 'TRAVEL']) {
    const art = itemArt(`STAR_${kind}_LOG`)
    cells.add(art.src + art.position)
  }
  expect(cells.size).toBe(9)
})
