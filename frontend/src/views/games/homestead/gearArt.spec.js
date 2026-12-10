import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { OFFHAND_ICONS } from '@/utils/games/homesteadDoll'
import { gearArt } from './gearArt'

const dir = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, dir), 'utf8'))

it('illustrates all main and off-hand tools and references real equipment', () => {
  const tools = [...read('tools.json').tools.map((row) => row.code), ...Object.keys(OFFHAND_ICONS)]
  const catalog = new Set([...tools, ...read('equipment.json').slots.map((row) => row.code)])
  for (const code of tools) expect(gearArt.has(code), code).toBe(true)
  for (const code of gearArt.keys()) expect(catalog.has(code), code).toBe(true)
})

it('fills all sixteen cells of each of the thirty-five equipment sheets', () => {
  const sheets = new Map()
  for (const { backgroundImage, backgroundPosition } of gearArt.values()) {
    if (!sheets.has(backgroundImage)) sheets.set(backgroundImage, new Set())
    sheets.get(backgroundImage).add(backgroundPosition)
  }
  const positions = [0, 100 / 3, 200 / 3, 100]
  const cells = new Set(positions.flatMap((x) => positions.map((y) => `${x}% ${y}%`)))
  expect(sheets.size).toBe(35)
  expect(gearArt.size).toBe(560)
  for (const sheet of sheets.values()) expect(sheet).toEqual(cells)
})
