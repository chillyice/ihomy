import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { groupedSkills, yardPages } from '@/utils/games/homesteadNavigation.js'

describe('homestead skill directory', () => {
  it('lists the eight yard pages, and groups all 22 skills once in server order', () => {
    const file = new URL('../../../../../backend/src/main/resources/content/homestead/skills.json', import.meta.url)
    const groups = groupedSkills(JSON.parse(readFileSync(file, 'utf8')).skills.reverse())
    expect(Object.keys(yardPages)).toEqual(['YARD', 'BAG', 'CODEX', 'GEAR', 'SHOP', 'QUEST', 'EXPLORE', 'DUNGEON'])
    expect(groups.map((g) => g.key)).toEqual(['gather', 'process', 'finish', 'service', 'combat'])
    expect(groups.map((g) => g.entries.map((s) => s.code))).toEqual([
      ['WOOD', 'FORAGE', 'FISHING', 'STONE', 'RANCH', 'FARM'],
      ['CRAFT', 'SEWING', 'FISHERY', 'SMITH', 'DAIRY', 'MILL'],
      ['COOKING', 'BREWING', 'ALCHEMY'],
      ['CONVERT', 'TRADE', 'ENHANCE', 'SALVAGE'],
      ['HUNT', 'WARD', 'EXORCISE'],
    ])
  })
})
