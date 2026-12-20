import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { OFFHAND_ICONS } from '@/utils/games/homesteadDoll'
import { gearArt, gearArtwork } from './gearArt'

const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, dir), 'utf8'))

it('illustrates every catalog item and tool with a dedicated cell', () => {
  const trailCodes = new Set(
    read('crafting-v2.json').trail.flatMap(({ skill }) => ['A', 'B', 'PAIR'].map((part) => `TRAIL_${skill}_${part}`)),
  )
  const codes = [
    ...read('equipment.json').slots.map((row) => row.code),
    ...read('tools.json').tools.map((row) => row.code),
    ...trailCodes,
    ...read('wilds.json').enemies.map(({ id }) => `WILD_GEAR_${id}`),
    ...Object.keys(OFFHAND_ICONS),
  ]
  expect(new Set(gearArt.keys())).toEqual(new Set(codes))
  const positions = [0, 100 / 3, 200 / 3, 100]
  const validCells = new Set(positions.flatMap((x) => positions.map((y) => `${x}% ${y}%`)))
  const occupied = new Set()
  const trailCells = new Set([0, 20, 40, 60, 80, 100].flatMap((x) => [0, 50, 100].map((y) => `${x}% ${y}%`)))
  for (const [code, { backgroundImage, backgroundPosition, backgroundSize }] of gearArt) {
    const trail = trailCodes.has(code)
    expect(backgroundSize, code).toBe(trail ? '600% 300%' : '400% 400%')
    expect((trail ? trailCells : validCells).has(backgroundPosition), code).toBe(true)
    const cell = `${backgroundImage} ${backgroundPosition}`
    expect(occupied.has(cell), code).toBe(false)
    occupied.add(cell)
  }
})

it('奖励装备图样沿用原件图标，不产生新的图集格', () => {
  expect(gearArtwork('R_TIDE_AMULET')).toBeTruthy()
  expect(gearArtwork('R_TIDE_AMULET')).toBe(gearArt.get('TIDE_AMULET'))
  expect(gearArtwork('R_UNKNOWN')).toBeUndefined()
})
