import { readFileSync } from 'node:fs'
import { it, expect } from 'vitest'
import { gateFor, routePin, climateAt, workLocation, workTier } from './atlasJourney'
import { villagePins, worldEdges, villageParents } from './villages'
import { pins } from './sceneAtlas'
const { buildings } = JSON.parse(
  readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/buildings.json', import.meta.url), 'utf8'),
)
const jobs = [
  { tier: 2, level: 13, skill: 'WOOD', targets: [{ action: 'CUT' }] },
  { tier: 2, level: 13, skill: 'STONE' },
]
it('unveils a region without marking all its jobs as unlocked', () => {
  const skills = [{ code: 'WOOD', level: 13 }]
  expect(gateFor('field', [{ tier: 1, level: 1 }])).toBe(1)
  expect(gateFor('sheaf', jobs)).toBe(13)
  expect(gateFor('sheaf', jobs, [])).toBe(13)
  expect(gateFor('sheaf', jobs, skills)).toBe(0)
  expect(gateFor('ZONE_STONE_T2', jobs, skills)).toBe(13)
  expect(gateFor('ZONE_WOOD_T2', jobs, skills)).toBe(0)
})
it('locates active gathering and workshop scenes at every map level', () => {
  const action = { code: 'CUT', skill: 'WOOD' }
  const location = workLocation(action, jobs)
  expect(workTier(action, jobs)).toBe(2)
  expect(routePin('world', location)).toBe('sheaf')
  expect(routePin('sheaf', location)).toBe('z:WOOD:2')
  expect(routePin('world', 'wood')).toBe('river')
  expect(routePin('river', 'wood')).toBe('town')
  expect(routePin('town', 'wood')).toBe('wood')
  expect(routePin('world', 'pond')).toBe('field')
  expect(routePin('world', '')).toBe('')
})
it('gives every world area an individual outline and every village a route', () => {
  for (const [, , key] of pins.world) expect(worldEdges[key]).toMatch(/^M.*Q.*Z$/)
  for (const [key, parent] of Object.entries(villageParents)) {
    expect(pins[parent].some((p) => p[2] === key)).toBe(true)
    expect(routePin('world', key)).toBeTruthy()
  }
  const targets = [...Object.values(villagePins).flat(), ...pins.town].map((p) => p[3])
  for (const [kind, count] of [
    ['trip', 10],
    ['stall', 4],
    ['sail', 6],
  ])
    expect(new Set(targets.filter((x) => x?.startsWith(kind + ':'))).size).toBe(count)
})
it('derives light and seasons using local time and honours explicit weather', () => {
  expect(climateAt(new Date(2026, 11, 23, 22), 'clear')).toEqual({ light: 'night', season: 'winter', weather: 'clear' })
  expect(climateAt(new Date(2026, 3, 7, 6), 'rain')).toEqual({ light: 'dawn', season: 'spring', weather: 'rain' })
  expect(climateAt(new Date(2026, 7, 7, 13), 'auto').season).toBe('summer')
  expect(climateAt(new Date(2026, 10, 7, 18), 'auto').light).toBe('dusk')
})

it('covers every upgradeable site on a local map', () => {
  const keys = new Set(
    Object.values(pins)
      .flat()
      .map((p) => p[3] || p[2]),
  )
  for (const row of buildings.filter((r) => !r.code.startsWith('DECOR_'))) {
    expect(keys.has('site:' + row.code) || Boolean(row.skill && keys.has(row.skill)), row.code).toBe(true)
  }
})
