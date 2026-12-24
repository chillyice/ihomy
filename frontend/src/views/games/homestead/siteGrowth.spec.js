import { describe, it, expect } from 'vitest'
import { readFileSync, existsSync } from 'node:fs'
import {
  workshopScene,
  fitInvestment,
  siteSkill,
  siteInterior,
  siteDestination,
  siteBackdrop,
  projectEffects,
  projectUpdates,
} from './siteGrowth'
import { sceneForTarget, workshops } from './sceneAtlas'
const { buildings } = JSON.parse(
  readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url), 'utf8'),
)
describe('site upgrades', () => {
  it('links the named and tiered scenes without treating the town as a facility', () => {
    expect(siteSkill('wood')).toBe('CRAFT')
    expect(siteSkill('pond')).toBe('FISHING')
    expect(siteSkill('mulberry')).toBe('WOOD')
    expect(siteSkill('z:FORAGE:6')).toBe('FORAGE')
    expect(siteSkill('town')).toBe('')
    for (const row of buildings.filter((r) => r.group !== 'DECOR' && !r.code.startsWith('DECOR_') && workshops[r.skill]))
      expect(siteSkill(sceneForTarget(siteDestination(row)))).toBe(row.skill)
  })
  it('loads one full scene per workshop stage and keeps decorations separate', () => {
    const scenes = new Set()
    for (const row of buildings) {
      if (!workshops[row.skill] || row.group === 'DECOR') {
        expect(workshopScene(row, 1)).toBeUndefined()
        continue
      }
      for (let level = 0; level <= row.max_level; level++) {
        const url = workshopScene(row, level)
        expect(url).toBeTruthy()
        expect(workshopScene({ ...row, level })).toBe(url)
        expect(scenes.has(url)).toBe(false)
        scenes.add(url)
      }
      expect(workshopScene(row, row.max_level + 1)).toBeUndefined()
    }
    expect(scenes.size).toBe(88)
    expect(workshopScene(undefined)).toBeUndefined()
  })
  it('uses the same tile at levels 1, 5 and 9 across three backgrounds', () => {
    for (const skill of Object.keys(workshops)) {
      const variants = [1, 4, 5, 8, 9, 10].map((level) => siteInterior(skill, level))
      expect(variants.map((x) => x.sheet)).toEqual(['townwork', 'townwork', 'guild', 'guild', 'masterwork', 'masterwork'])
      expect(new Set(variants.map((x) => x.index)).size).toBe(1)
    }
    for (const r of buildings)
      for (let l = 0; l <= r.max_level; l++) {
        const t = siteBackdrop(r, l)
        if (t) expect(existsSync(new URL('../../../assets/games/homestead/atlas/set-' + t.sheet + '.webp', import.meta.url))).toBe(true)
      }
  })
  it('does not announce previews, reloads or elapsed clocks as completion', () => {
    const pending = { code: 'WORKSHOP', level: 4, phase: 'constructing' }
    const due = { ...pending, phase: 'confirming' }
    const done = { code: 'WORKSHOP', level: 5 }
    expect(projectUpdates(undefined, [done])).toEqual([])
    expect(projectUpdates([pending], [due])).toEqual([])
    expect(projectUpdates([due], [done])).toEqual([done])
    expect(projectUpdates([done], [done])).toEqual([])
  })
  it('keeps hours separate from basis points and does not change content', () => {
    const effects = [{ bp: 250 }, { hours: 2 }]
    expect(projectEffects(effects, 4)).toEqual([
      { bp: 1000, hours: 0 },
      { hours: 8, bp: 0 },
    ])
    expect(effects[0].bp).toBe(250)
  })
})

it('trims surplus materials while keeping the final partial unit', () => {
  const stock = [
    { item: 'A', qty: 10, valueMs: 1500 },
    { item: 'B', qty: 1, valueMs: 200 },
  ]
  expect(fitInvestment(stock, 0)).toEqual([])
  expect(fitInvestment(stock, 3000)).toEqual([{ item: 'A', qty: 2, valueMs: 1500 }])
  expect(fitInvestment(stock, 3201)).toEqual([{ item: 'A', qty: 3, valueMs: 1500 }])
  expect(fitInvestment(stock, 3199).map((r) => r.qty)).toEqual([2, 1])
  expect(fitInvestment(stock, 20000)).toEqual(stock)
  expect(stock[0].qty).toBe(10)
})
