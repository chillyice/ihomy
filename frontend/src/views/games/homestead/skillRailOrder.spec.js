import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { railGroups, yardPages } from '@/utils/games/homesteadNavigation.js'

describe('homestead skill directory', () => {
  it('places skills immediately after gear among the yard pages and keeps the trades and combat attributes in order', () => {
    const file = new URL('../../../../../backend/src/main/resources/content/homestead/skills.json', import.meta.url)
    const codes = ['VITALITY', 'QI', 'SPIRIT', 'ATTACK', 'MELEE', 'RANGED', 'MAGIC']
    const rows = codes.map((code) => ({ code, icon: '★', level: 0, xp: 3, nextXp: 12 }))
    const groups = railGroups(JSON.parse(readFileSync(file, 'utf8')).skills.reverse(), rows, (key) => key)
    expect(Object.keys(yardPages)).toEqual([
      'BAG',
      'GEAR',
      'SKILLS',
      'TRAIL',
      'WILD',
      'YARD',
      'RIVER',
      'QUEST',
      'WEEKLY',
      'APPRENTICE',
      'SHOP',
      'CODEX',
      'CHAIN',
    ])
    expect(groups.map((g) => g.key)).toEqual(['gather', 'process', 'finish', 'service', 'combat'])
    expect(groups.map((g) => g.entries.map((s) => s.code))).toEqual([
      ['WOOD', 'FORAGE', 'FISHING', 'STONE', 'RANCH', 'FARM'],
      ['CRAFT', 'SEWING', 'FISHERY', 'SMITH', 'DAIRY', 'MILL'],
      ['COOKING', 'BREWING', 'ALCHEMY'],
      ['CONVERT', 'TRADE', 'ENHANCE', 'SALVAGE'],
      [...codes.map((code) => 'PROF:' + code), 'EXPLORE'],
    ])
    const combat = groups.at(-1).entries
    expect(combat.filter((entry) => entry.profession).map((entry) => entry.profession)).toEqual(codes)
    expect(combat[0]).toMatchObject({ name: 'games.homestead.professions.VITALITY', level: 0, need: 12, percent: 25 })
  })
})
