import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { arsenalTrim, combatActions, weaponMount, workActions } from './characterActions'
import { armedGesture, combatReactions } from './characterCombatActions'
import { gearArt } from './gearArt'
import { skillArt } from './skillArt'

const catalog = new URL('../../../../../backend/src/main/resources/content/homestead/', import.meta.url)
const read = (file) => JSON.parse(readFileSync(new URL(file, catalog), 'utf8'))

it('provides a gesture for every attack type including unarmed combat', () => {
  const weapons = read('equipment.json')
    .slots.map((slot) => slot.attack_type)
    .filter(Boolean)
  expect(new Set(Object.keys(combatActions))).toEqual(new Set(['UNARMED', ...weapons, 'BLUNT']))
})

it('武库按武器实物定位，战锤、重锤和旧盾击动作互不混用', () => {
  const hammer = weaponMount({ artCode: 'AR_HAMMER_50' })
  const maul = weaponMount({ artCode: 'AR_MAUL_50' })
  expect(hammer.size).toBeLessThan(maul.size)
  expect(hammer).toEqual(weaponMount({ artCode: 'AR_HAMMER_50', attackType: 'BLUNT' }))
  expect(combatActions.BLUNT).not.toEqual(combatActions.BASH)
  expect(armedGesture('AR_HAMMER_50', combatActions.BLUNT).supportGrip).toBeUndefined()
  expect(armedGesture('AR_MAUL_50', combatActions.BLUNT).supportGrip).toBeTruthy()
  expect(armedGesture('AR_MAUL_50', combatReactions.HIT)).toBe(combatReactions.HIT)
  const spell = armedGesture('AR_STAFF_WOOD_25', combatReactions.SPELL)
  expect(spell.supportGrip).toBeTruthy()
  expect(spell.release).toBe(false)
  expect(spell.timing).toEqual(combatReactions.SPELL.timing)
  for (const code of gearArt.keys()) {
    if (!/^AR_(?:HAMMER|MAUL|LANCE|GREATSWORD|STAFF|BOW|CROSSBOW)_/.test(code)) continue
    const mount = weaponMount({ artCode: code })
    expect(mount.tip, code).toHaveLength(2)
    for (const n of [mount.x, mount.y, ...mount.tip]) expect(n > 0 && n < 1, code).toBe(true)
  }
  expect(new Set([25, 50, 75, 100].map((n) => arsenalTrim('AR_ROBE_' + n))).size).toBe(4)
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
