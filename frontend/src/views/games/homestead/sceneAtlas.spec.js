import { stations } from './sceneWork'
import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import {
  battleTerrain,
  encounterTier,
  sceneForTarget,
  sceneTile,
  workshops,
  locate,
  areaOf,
  resolveJob,
  points,
  maps,
  yardScenes,
  regions,
  jobTier,
} from './sceneAtlas'
import { terrainEdge } from './villages'
import { atlasMessages } from './atlasMessages'
const data = (name) =>
  JSON.parse(
    readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + name + '.json', import.meta.url), 'utf8'),
  )
const { gatheringJobs: jobs, actions } = data('production-v2')
describe('homestead scene navigation', () => {
  it('connects the three rooms to all six production skills and personal pages', () => {
    const targets = yardScenes.flatMap((id) =>
      points(id).map(([x, y, key, to]) => {
        expect(terrainEdge(id, key, x, y)).toMatch(/^M.*Q.*Z$/)
        expect(atlasMessages.en[key]).toBeTruthy()
        return to || key
      }),
    )
    expect(targets).toEqual(expect.arrayContaining([...stations, ...yardScenes, 'BAG', 'GEAR', 'QUEST', 'CODEX']))
  })
  it('has a separate town and nine independent regional maps', () => {
    expect(points('world').map((row) => row[2])).toEqual(['river', ...regions])
    expect(new Set(regions).size).toBe(9)
    for (const [i, key] of regions.entries()) {
      const bytes = readFileSync(new URL('../../../assets/games/homestead/atlas/' + key + '.webp', import.meta.url))
      expect(bytes.toString('ascii', 8, 12)).toBe('WEBP')
      for (const [x, y, label] of points(key)) {
        expect(x).toBeGreaterThan(0)
        expect(y).toBeLessThan(100)
        expect(terrainEdge(key, label, x, y)).toMatch(/^M.*Q.*Z$/)
      }
      const sites = points(key).filter((row) => row[2].startsWith('ZONE_'))
      expect(sites).toHaveLength(6)
      expect(sites.every((row) => row[2].endsWith('_T' + (i + 1)))).toBe(true)
    }
  })
  it('routes each zone to an available tier job', () => {
    for (const z of data('zones').zones) {
      const key = resolveJob(actions, jobs, z.skill, z.tier)
      expect(key).toBeTruthy()
      const action = actions.find((a) => a.code === key)
      expect(action.skill).toBe(z.skill)
      expect(jobTier(action, jobs)).toBe(z.tier)
      const region = areaOf(z.tier)
      const entry = points(region).find((p) => p[2] === z.code)
      expect(entry).toBeTruthy()
      const scene = locate(action, jobs)
      expect(scene).toBe(entry[3])
      expect(sceneForTarget(points(scene)[0][3])).toBe(scene)
      expect(points(scene)[0][3]).toBe('z:' + z.skill + ':' + z.tier)
      expect(atlasMessages.zh[z.code]).toBe(z.name)
    }
  })
  it('has translations and keeps the dungeon separate from the wild route', () => {
    for (const id of [...maps, 'home', 'wood', 'pond', 'mulberry']) {
      for (const [, , key] of points(id)) expect(atlasMessages.en[key]).toBeTruthy()
    }
    expect([...points('field'), ...points('bamboo')].map((a) => a[3])).toEqual(expect.arrayContaining(['d:HUNT_1', 'w:0']))
  })
  it('maps every workshop and gathering location to a translated scene with artwork', () => {
    const keys = new Set()
    const art = new Set()
    for (const scene of [...Object.keys(workshops), ...data('zones').zones.map((z) => 'z:' + z.skill + ':' + z.tier)]) {
      const { sheet, index, title } = sceneTile(scene)
      expect(index).toBeGreaterThanOrEqual(0)
      expect(index).toBeLessThan(9)
      expect(atlasMessages.en[title]).toBeTruthy()
      expect(atlasMessages.zh[title]).toBeTruthy()
      keys.add(sheet + ':' + index)
      art.add(sheet)
    }
    expect(keys.size).toBe(63)
    for (const sheet of [...art, 'battle']) {
      const bytes = readFileSync(new URL('../../../assets/games/homestead/atlas/set-' + sheet + '.webp', import.meta.url))
      expect(bytes.toString('ascii', 8, 12)).toBe('WEBP')
    }
  })
  it('shows only battles for the selected rank, including deep routes and wild sites', () => {
    const order = ['HUNT_1', 'WARD_1', 'EXORCISE_1', 'HUNT_4', 'WARD_4', 'EXORCISE_4', 'HUNT_7', 'WARD_7', 'EXORCISE_7']
    expect(
      points('river')
        .map((row) => row[2])
        .sort(),
    ).toEqual(['dojo', 'home', 'market', 'school', 'town'])
    order.forEach((code, index) => {
      const tier = index + 1
      const entries = points(areaOf(tier))
      expect(entries.map((row) => row[3]).filter((to) => to?.startsWith('d:'))).toEqual(['d:' + code])
      expect(encounterTier(code + '_DEEP')).toBe(tier)
      expect(entries.map((row) => row[3]).filter((to) => to?.startsWith('w:'))).toEqual({ 4: ['w:1'], 7: ['w:2'], 9: ['w:3'] }[tier] || [])
      for (const [, , key] of entries) expect(atlasMessages.en[key]).toBeTruthy()
    })
  })
  it('retains the same terrain in the deep dungeon and settlement', () => {
    const routes = Array.from({ length: 9 }, (_, i) => points(areaOf(i + 1)))
      .flat()
      .map((row) => row[3])
      .filter((to) => to?.startsWith('d:'))
      .map((to) => to.slice(2))
    expect(new Set(routes.map((code) => battleTerrain(code).backgroundPosition)).size).toBe(9)
    for (const code of routes) expect(battleTerrain(code + '_DEEP')).toEqual(battleTerrain(code))
  })
  it('has each actor animation sheet', () => {
    for (const id of ['duel', 'melee', 'spell', 'fish', 'gather', 'ranch', 'field', 'studio', 'saw']) {
      const data = readFileSync(new URL('../../../assets/games/homestead/atlas/motion-' + id + '.webp', import.meta.url))
      expect(data.toString('ascii', 8, 12)).toBe('WEBP')
    }
  })
  it('handles idle and unavailable production content', () => {
    expect(locate(null, [])).toBe('home')
    expect(locate({ skill: 'CRAFT' }, [])).toBe('wood')
    expect(resolveJob([], [], 'WOOD', 1)).toBeNull()
    expect(resolveJob([{ code: 'ZONE_WOOD_T1' }], [], 'WOOD', 1)).toBe('ZONE_WOOD_T1')
  })
})
