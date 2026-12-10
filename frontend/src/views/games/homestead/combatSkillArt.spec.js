import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { combatSkillArt } from './combatSkillArt'

it('gives each common and ranged skill a distinct cell in the illustrated atlas', () => {
  const file = new URL('../../../../../backend/src/main/resources/content/homestead/battle-skills.json', import.meta.url)
  const { skills } = JSON.parse(readFileSync(file, 'utf8'))
  const codes = skills.filter(({ school }) => school === 'COMMON' || school === 'RANGED').map(({ code }) => code)
  expect([...combatSkillArt.keys()].sort()).toEqual(codes.sort())
  const cells = [...combatSkillArt.values()].map(({ backgroundImage, backgroundPosition }) => `${backgroundImage} ${backgroundPosition}`)
  expect(new Set(cells).size).toBe(codes.length)
})
