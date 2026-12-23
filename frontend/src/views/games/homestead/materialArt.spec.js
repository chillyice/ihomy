import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { materialArt } from './materialArt'

const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const load = (name) => JSON.parse(readFileSync(new URL(name, dir), 'utf8'))
const zones = load('zones.json')
const { actions } = load('actions.json')

describe('homestead material art', () => {
  it('covers every item in the server catalog, including regional items', () => {
    const itemCodes = [...load('items.json').items, ...zones.items].map((item) => item.code)
    itemCodes.push(...load('wilds.json').enemies.map(({ id }) => `WILD_DROP_${id}`))
    itemCodes.push(...['REEDS', 'LOOM', 'KILN', 'HERON', 'STARS', 'BELL'].map((route) => 'RIVER_MAT_' + route))
    for (const code of itemCodes) expect(materialArt[code], code).toBeDefined()
  })

  it('illustrates every skill essence and every gem tier', () => {
    const essences = load('skills.json').skills.map(({ code }) => 'ESSENCE_' + code)
    const gems = load('gems.json').gems.map(({ code }) => code)
    for (const code of [...essences, ...gems]) expect(materialArt[code], code).toBeDefined()
  })

  it('covers ordinary yields from all nine gathering tiers', () => {
    const gatheringSkills = new Set(zones.zones.map((zone) => zone.skill))
    const yields = [...actions, ...zones.gather_actions]
      .filter((action) => gatheringSkills.has(action.skill) && action.level <= 100 && !action.inputs?.length && !action.battle)
      .flatMap((action) => action.yields.map((out) => out.item))
    expect(new Set(yields).size).toBeGreaterThanOrEqual(162)
    for (const code of yields) expect(materialArt[code], code).toBeDefined()
  })

  it('illustrates the twelve selected products of starter recipes', () => {
    const products = [
      'WOOD_PLANK',
      'WOODEN_BUCKET',
      'LINEN_CLOTH',
      'BERRY_WINE',
      'SALTED_MINNOW',
      'DRIED_MINNOW',
      'ROUGH_GRIND',
      'IRON_INGOT',
      'FRESH_CHEESE',
      'EGG_CUSTARD',
      'BEAN_MEAL',
      'SOY_MILK',
    ]
    const recipes = actions.filter((action) => action.level === 1 && action.inputs?.length)
    const recipeOutputs = new Set(recipes.flatMap((action) => action.yields.map((out) => out.item)))
    for (const code of products) {
      expect(recipeOutputs.has(code), code).toBe(true)
      expect(materialArt[code], code).toBeDefined()
    }
  })

  it('maps every regional item to a production-v2 material', () => {
    const production = load('production-v2.json')
    const byLegacy = new Map(production.materials.map((row) => [row.legacyItem, row]))
    for (const item of zones.items) {
      const material = byLegacy.get(item.code)
      expect(material?.item, item.code).toBeTruthy()
    }
  })

  it('gives each item its own valid cell on a 4 × 4 sheet', () => {
    const cells = new Set()
    const offsets = [0, 100 / 3, 200 / 3, 100].map((value) => `${value}%`)
    for (const [code, { src, position }] of Object.entries(materialArt)) {
      expect(src).toBeTruthy()
      const [x, y] = position.split(' ')
      expect(offsets).toContain(x)
      expect(offsets).toContain(y)
      const cell = `${src} ${position}`
      expect(cells.has(cell), code).toBe(false)
      cells.add(cell)
    }
  })
})
