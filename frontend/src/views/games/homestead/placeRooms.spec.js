import { readFileSync } from 'node:fs'
import { describe, it, expect } from 'vitest'
import { districts, paintedEdge } from './districtScenes'
import { localRoom, roomFor, roomStops, harvestRoutes } from './placeRooms'
import { atlasMessages } from './atlasMessages'
import { routePin } from './atlasJourney'
import { points, sceneForTarget, workshops } from './sceneAtlas'
import { workshopStops } from './workshopFloor'
import { isTraining } from './trainingPeak'

const data = (name) =>
  JSON.parse(
    readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + name + '.json', import.meta.url), 'utf8'),
  )
const { buildings } = data('buildings')
const { gatheringJobs: jobs } = data('production-v2')
const sites = buildings.filter((row) => row.group !== 'DECOR')
function checkImage(key) {
  const file = readFileSync(new URL('../../../assets/games/homestead/atlas/scenery/' + key + '.webp', import.meta.url))
  expect(file.toString('ascii', 8, 12), key).toBe('WEBP')
}
describe('painted districts and playable workplaces', () => {
  it('splits the quay into streets, with a matching building or path behind every label', () => {
    for (const [area, rows] of Object.entries(districts)) {
      if (area !== 'town') checkImage(area)
      expect(rows.length).toBeLessThanOrEqual(7)
      for (const [x, y, key] of rows) {
        expect(paintedEdge(area, key)).toMatch(/^M[\d. L]+Z$/)
        expect(x).toBeGreaterThan(0)
        expect(y).toBeLessThan(100)
      }
    }
    const street = (key) => points(key).map((p) => p[3] || p[2])
    expect(street('town')).toEqual(['CRAFT', 'SEWING', 'kitchens', 'foundry', 'stall:CRAFT', 'pier'])
    expect(street('pier')).toEqual(['dock:voyage', 'waters', 'TRADE', 'dock:cargo'])
    for (const [skill, lane] of [
      ['SMITH', 'foundry'],
      ['COOKING', 'kitchens'],
      ['TRADE', 'pier'],
    ]) {
      expect(routePin('town', skill)).toBe(lane)
      expect(street(lane)).toContain(skill)
    }
  })
  it('opens a different room for each of the 26 sites and retains an onsite management action', () => {
    expect(sites).toHaveLength(26)
    expect(new Set(sites.map(roomFor)).size).toBe(26)
    for (const row of sites) {
      const id = roomFor(row)
      const room = localRoom(id)
      let actions
      if (workshops[row.skill]) {
        expect(id).toBe(sceneForTarget(row.skill))
        actions = workshopStops(row.skill, row).map((p) => p.target)
      } else {
        expect(room?.code).toBe(row.code)
        expect(routePin('world', id)).toBeTruthy()
        if (isTraining(row.code)) expect(room.practice).toBe(true)
        else checkImage(room.art)
        const stops = id === 'school' ? points(id) : roomStops(room, null)
        for (const [, , key] of stops) for (const language of ['zh', 'en']) expect(atlasMessages[language][key], key).toBeTruthy()
        actions = stops.map((p) => p[3])
      }
      expect(actions).toContain('site:' + row.code)
      expect(actions.length).toBeGreaterThan(1)
    }
    expect(roomFor({ code: 'DECOR_WOOD', group: 'DECOR', skill: 'WOOD' })).toBe('')
    expect(localRoom('place:UNKNOWN')).toBeUndefined()
  })
  it('shows all nine real gathering tiers per trade with live stock, without dispatching', () => {
    for (const skill of ['FARM', 'RANCH', 'WOOD', 'FORAGE', 'FISHING', 'STONE']) {
      const inventory = { SMALL_TIMBER: 34 }
      const routes = harvestRoutes(skill, jobs, [{ code: skill, level: 1 }], inventory)
      expect(routes).toHaveLength(9)
      expect(routes[0].locked).toBe(false)
      expect(routes[8].locked).toBe(true)
      if (skill === 'WOOD') expect(routes[0].items).toContainEqual({ code: 'SMALL_TIMBER', qty: 34 })
      const room = localRoom(roomFor(sites.find((r) => r.skill === skill)))
      for (const route of routes) expect(roomStops(room, route)[0][3]).toBe('z:' + skill + ':' + route.tier)
      expect(inventory.SMALL_TIMBER).toBe(34)
    }
  })
  it('keeps the existing market and expedition focuses when entering their own scenes', () => {
    const destinations = Object.values(districts)
      .flat()
      .map((p) => p[3])
      .filter((p) => /^(trip|stall):/.test(p))
    expect(new Set(destinations).size).toBe(14)
    for (const id of destinations) {
      const room = localRoom(id)
      if (room.market) checkImage(room.art)
      else expect(room.tile.index).toBeLessThan(9)
      expect(roomStops(room)[0][3]).toBe(id)
    }
  })
})
