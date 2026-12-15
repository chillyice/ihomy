import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { combatActions, weaponMount, workActions } from './characterActions'
import { gearArt } from './gearArt'
import { skillArt } from './skillArt'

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
  const skills = [...tools.map((tool) => tool.skill), 'STARGAZING', 'GEMCUTTING']
  expect(new Set(Object.keys(workActions))).toEqual(new Set(skills))
  for (const skill of skills) expect(skillArt[skill], skill).toBeTruthy()
  for (const tool of tools) expect(gearArt.has('T_' + tool.skill)).toBe(true)
})

it('keeps equipped and attacking weapons on the same illustrated grip', () => {
  for (const gear of read('equipment.json').slots.filter((entry) => entry.attack_type)) {
    const idle = weaponMount({ artCode: gear.code })
    expect(weaponMount({ artCode: gear.code, attackType: gear.attack_type }), gear.code).toEqual(idle)
  }
  expect(weaponMount({ artCode: 'HONED_THRUST' })).toMatchObject({ x: 28 / 199, y: 176 / 199 })
  expect(weaponMount({ artCode: 'IRON_SWORD' })).toMatchObject({ turn: 180 })
})
