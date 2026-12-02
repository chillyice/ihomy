import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { placeArt } from './placeArt'

const load = (file) =>
  JSON.parse(readFileSync(new URL('../../../../../backend/src/main/resources/content/homestead/' + file, import.meta.url), 'utf8'))
const codes = (rows) => rows.map((row) => row.code)

describe('homestead place and combat attribute illustrations', () => {
  it('covers the gathering, expedition, battle, yard and attribute catalogs', () => {
    const regions = load('actions.json')
      .actions.filter((row) => row.battle && row.code.includes('_BOSS_'))
      .map((row) => row.code.replace('_BOSS_', '_'))
    const expected = [
      ...codes(load('zones.json').zones),
      ...codes(load('expeditions.json').regions),
      ...regions,
      ...regions.map((code) => code + '_DEEP'),
      ...codes(load('buildings.json').buildings),
      ...codes(load('professions.json')),
    ]
    expect(Object.keys(placeArt).sort()).toEqual(expected.sort())
  })

  it('gives every entry a distinct cell in a 4 by 4 sheet', () => {
    const cells = new Set()
    const offsets = [0, 100 / 3, 200 / 3, 100].map((n) => n + '%')
    for (const [code, { src, position }] of Object.entries(placeArt)) {
      expect(src, code).toBeTruthy()
      expect(
        position.split(' ').every((offset) => offsets.includes(offset)),
        code,
      ).toBe(true)
      const cell = src + ' ' + position
      expect(cells.has(cell), code).toBe(false)
      cells.add(cell)
    }
  })
})
