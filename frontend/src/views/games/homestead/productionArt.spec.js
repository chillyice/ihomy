import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { materialArt } from './materialArt'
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

it('keeps production art distinct from legacy materials and other recipes except for tiers of the same supply', () => {
  const load = (file) =>
    JSON.parse(
      readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + file + '.json', import.meta.url), 'utf8'),
    )
  const routes = ['HILLSIDE', 'WETLAND', 'WORKSHOP', 'VEIN', 'FERRY', 'PEAK']
  const codes = [
    ...Object.keys(materialArt),
    ...load('production-v2').items.map(({ code }) => code),
    ...load('practice').items.map(({ code }) => code),
    ...routes.map((route) => 'STAR_' + route + '_MAP'),
    'STAR_WILD_LOG',
    'STAR_CRAFT_LOG',
    'STAR_TRAVEL_LOG',
    'ESSENCE_STARGAZING',
    'ESSENCE_GEMCUTTING',
  ]
  const cells = new Map()
  for (const code of codes) {
    const art = itemArt(code)
    expect(art?.src, code).toBeTruthy()
    const cell = art.src + ' ' + art.position
    const family = code.replace(/_T[1-9]_(CARE|WORK|FIELD)_ITEM$/, '_$1_ITEM')
    if (cells.has(cell)) expect(cells.get(cell), code).toBe(family)
    cells.set(cell, family)
  }
})
