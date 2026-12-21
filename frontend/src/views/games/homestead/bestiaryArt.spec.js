import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { bestiaryArt } from './bestiaryArt'
import { formationCells, waveFoes } from '@/utils/games/homesteadBattle'

const catalog = new URL('../../../../../backend/src/main/resources/content/homestead/monsters.json', import.meta.url)
const { monsters } = JSON.parse(readFileSync(catalog, 'utf8'))

it('shows each monster in the catalog, sharing portraits only for the same species', () => {
  const tiles = new Map()
  const byName = new Map()
  for (const { code, battle } of monsters) {
    const portrait = bestiaryArt(code)
    expect(portrait?.backgroundImage, code).toBeTruthy()
    const tile = portrait.backgroundImage + portrait.backgroundPosition
    if (tiles.has(tile)) expect(tiles.get(tile), code).toBe(battle.name)
    if (byName.has(battle.name)) expect(byName.get(battle.name), code).toBe(tile)
    tiles.set(tile, battle.name)
    byName.set(battle.name, tile)
  }
  expect(byName.size).toBeGreaterThan(0)
})

it('preserves the original foe codes and empty slots when several foes share a portrait', () => {
  const wave = {
    foes: [
      { slot: 7, code: 'TRACK_DEER', hp0: 0 },
      { slot: 0, code: 'EXORCISE_PATROL_3', hp0: 20 },
      { slot: 4, code: 'HUNT_BOSS_1', hp0: 45, boss: true },
    ],
  }
  const cells = formationCells(waveFoes(wave))
  expect(cells.map((cell) => cell.foe?.code || '-')).toEqual([
    'EXORCISE_PATROL_3',
    '-',
    '-',
    '-',
    'HUNT_BOSS_1',
    '-',
    '-',
    'TRACK_DEER',
    '-',
  ])
  expect(cells[4].foe.boss).toBe(true)
  expect(cells[7].foe.hp).toBe(0)
  expect(bestiaryArt(cells[0].foe.code)).toEqual(bestiaryArt(cells[7].foe.code))
})

it('maps the wild roster to sixteen individual tiles and keeps the fallback for unknown codes', () => {
  const positions = Array.from({ length: 16 }, (_, id) => bestiaryArt(`WILD_${id}`).backgroundPosition)
  expect(new Set(positions).size).toBe(16)
  expect(bestiaryArt('WILD_16')).toBeUndefined()
  expect(bestiaryArt('UNKNOWN')).toBeUndefined()
})
