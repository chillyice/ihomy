import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { combatSkillArt } from './combatSkillArt'
import { materialArt } from './materialArt'
import { statArt } from './statArt'

it('gives every player combat skill its own illustrated cell', () => {
  const file = new URL('../../../../../backend/src/main/resources/content/homestead/battle-skills.json', import.meta.url)
  const { skills } = JSON.parse(readFileSync(file, 'utf8'))
  const codes = skills.map(({ code }) => code)
  expect([...combatSkillArt.keys()].sort()).toEqual(codes.sort())
  const cells = [...combatSkillArt.values()].map(({ backgroundImage, backgroundPosition }) => `${backgroundImage} ${backgroundPosition}`)
  expect(new Set(cells).size).toBe(codes.length)
})

it('兵法、书卷和属性图标坐标与 SVG 原图逐一对应', () => {
  const read = (file) => readFileSync(new URL('../../../assets/games/homestead/' + file + '.svg', import.meta.url), 'utf8')
  const skillSvg = read('combat-routes')
  const bookSvg = read('materials-routes')
  const offset = (index) => ((index % 4) * 100) / 3 + '% ' + (Math.floor(index / 4) * 100) / 3 + '%'
  const entries = [...skillSvg.matchAll(/<g id="([A-Z_]+)" transform="translate\((\d+) (\d+)\)"/g)]
  expect(entries).toHaveLength(15)
  for (const [, code, x, y] of entries) {
    const i = Number(y) / 20 + Number(x) / 80
    const art = i < 12 ? combatSkillArt.get(code) : statArt[code]
    expect(art?.backgroundImage, code).toContain('combat-routes.svg')
    expect(art?.backgroundPosition, code).toBe(offset(i))
    if (i < 12) {
      expect(bookSvg).toContain('id="BOOK_' + code + '" transform="translate(' + x + ' ' + y + ')"')
      expect(materialArt['BOOK_' + code].src).toContain('materials-routes.svg')
      expect(materialArt['BOOK_' + code].position).toBe(offset(i))
    }
  }
})
