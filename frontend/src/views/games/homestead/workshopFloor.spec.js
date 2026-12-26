import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { workshops } from './sceneAtlas'
import { stations } from './sceneWork'
import { preparationBook, workshopMessages, workshopStops } from './workshopFloor'
const data = (name) =>
  JSON.parse(
    readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + name + '.json', import.meta.url), 'utf8'),
  )

describe('workshop floor', () => {
  it('keeps work, stock, construction and fittings on their own painted surfaces', () => {
    const { buildings } = data('buildings')
    for (const skill of Object.keys(workshops)) {
      const row = buildings.find((r) => r.skill === skill && r.group !== 'DECOR')
      const decor = buildings.find((r) => r.skill === skill && r.group === 'DECOR')
      const stops = workshopStops(skill, row, decor)
      expect(stops[0].target).toBe(skill)
      expect(stops[0].x).toBeLessThan(25)
      expect(stops[1].x).toBeGreaterThan(75)
      expect(stops[1].role).toBe(stations.includes(skill) ? 'prep' : 'service')
      if (skill === 'SALVAGE') expect(stops).toHaveLength(2)
      else {
        expect(stops.slice(2).map((s) => s.target)).toEqual(['site:' + row.code, 'site:' + decor.code])
        expect(
          workshopStops(skill, { ...row, phase: 'preparing' }, { ...decor, phase: 'constructing' })
            .slice(2)
            .map((s) => s.label),
        ).toEqual(['floorProject', 'floorFitting'])
      }
      for (const stop of stops) for (const language of ['zh', 'en']) expect(workshopMessages[language][stop.label]).toBeTruthy()
    }
    expect(workshopStops('FARM')).toEqual([])
    expect(workshopStops('TRADE')[1].target).toBe('CONVERT')
    expect(workshopStops('ENHANCE')[1].target).toBe('GEAR')
    expect(workshopStops('SALVAGE')[1].target).toBe('BAG')
  })
  it('prepares recipes for the selected craft from existing inputs', () => {
    const { actions } = data('production-v2')
    for (const skill of stations) {
      const empty = preparationBook(skill, actions, {}, 1)
      expect(empty.length).toBeGreaterThan(0)
      expect(empty.every(({ recipe }) => recipe.skill === skill && recipe.inputs.length)).toBe(true)
      const target = empty.at(-1).recipe
      const stock = Object.fromEntries(target.inputs.map(({ item, qty }) => [item, qty]))
      expect(preparationBook(skill, actions, stock, 150)[0].state).toBe('READY')
      expect(preparationBook(skill, actions, {}, 150).some(({ state }) => state === 'READY')).toBe(false)
    }
  })
  it('respects skill and building gates and the combined amount of repeated ingredients', () => {
    const recipes = [
      { code: 'A', skill: 'BREWING', level: 6, inputs: [{ item: 'PEA', qty: 1 }] },
      { code: 'B', skill: 'BREWING', level: 1, requireBuilding: 'WINE_CELLAR', requireBuildingLevel: 5, inputs: [{ item: 'PEA', qty: 1 }] },
      {
        code: 'C',
        skill: 'BREWING',
        level: 1,
        inputs: [
          { item: 'PEA', qty: 1 },
          { item: 'PEA', qty: 2 },
        ],
      },
      { code: 'D', skill: 'BREWING', level: 2, inputs: [{ item: 'PEA', qty: 1 }] },
    ]
    const inventory = Object.freeze({ PEA: 2 })
    expect(preparationBook('BREWING', recipes, inventory, 2, { code: 'WINE_CELLAR', level: 4 }).map(({ state }) => state)).toEqual([
      'READY',
      'MATERIALS',
      'BUILDING',
      'LOCKED',
    ])
    expect(preparationBook('BREWING', recipes, inventory, 2, { code: 'WINE_CELLAR', level: 5 })[0].recipe.code).toBe('B')
  })
})
