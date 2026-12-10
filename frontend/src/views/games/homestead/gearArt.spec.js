import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { OFFHAND_ICONS } from '@/utils/games/homesteadDoll'
import { gearArt } from './gearArt'

const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, dir), 'utf8'))

it('illustrates every catalog item and tool with a dedicated cell', () => {
  const codes = [
    ...read('equipment.json').slots.map((row) => row.code),
    ...read('tools.json').tools.map((row) => row.code),
    ...Object.keys(OFFHAND_ICONS),
  ]
  expect(new Set(gearArt.keys())).toEqual(new Set(codes))
  const positions = [0, 100 / 3, 200 / 3, 100]
  const validCells = new Set(positions.flatMap((x) => positions.map((y) => `${x}% ${y}%`)))
  const occupied = new Set()
  for (const [code, { backgroundImage, backgroundPosition }] of gearArt) {
    expect(validCells.has(backgroundPosition), code).toBe(true)
    const cell = `${backgroundImage} ${backgroundPosition}`
    expect(occupied.has(cell), code).toBe(false)
    occupied.add(cell)
  }
})
