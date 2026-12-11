import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { combatActions, workActions } from './characterActions'
import { gearArt } from './gearArt'

const catalog = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, catalog), 'utf8'))

it('provides a gesture for every attack type including unarmed combat', () => {
  const weapons = read('equipment.json')
    .slots.map((slot) => slot.attack_type)
    .filter(Boolean)
  expect(new Set(Object.keys(combatActions))).toEqual(new Set(['UNARMED', ...weapons]))
})

it('matches every working gesture to its activity tool sprite', () => {
  const tools = read('tools.json').tools
  expect(new Set(Object.keys(workActions))).toEqual(new Set(tools.map((tool) => tool.skill)))
  for (const tool of tools) expect(gearArt.has('T_' + tool.skill)).toBe(true)
})
