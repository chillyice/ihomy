import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import {
  COMBAT_STATS,
  GEAR_SCHOOLS,
  STAT_GROUPS,
  groupedStats,
  percentText,
  statKey,
  statMeta,
  statValueText,
  topStats,
} from './homesteadStats.js'

const ENUM = new URL('../../../../backend/src/main/java/com/ihomy/homestead/content/CombatStat.java', import.meta.url)

function backendStats() {
  const source = readFileSync(ENUM, 'utf8')
  return [...source.matchAll(/^ {4}([A-Z_]+)\(Unit\.(FLAT|BP), Group\.([A-Z]+)/gm)].map((m) => ({
    id: m[1],
    bp: m[2] === 'BP',
    group: m[3],
  }))
}

describe('homesteadStats 属性目录', () => {
  it('44 项且顺序/单位/分组与后端 CombatStat 枚举一致', () => {
    const rows = backendStats()
    expect(rows).toHaveLength(44)
    expect(COMBAT_STATS.map(({ id, bp, group }) => ({ id, bp, group }))).toEqual(rows)
  })

  it('id 唯一,分组与流派名单固定', () => {
    expect(new Set(COMBAT_STATS.map((stat) => stat.id)).size).toBe(COMBAT_STATS.length)
    expect(STAT_GROUPS).toEqual(['BASE', 'OFFENSE', 'DEFENSE', 'UTILITY'])
    expect(GEAR_SCHOOLS).toEqual(['COMMON', 'MELEE', 'RANGED', 'MAGIC'])
    expect(statMeta('hp').id).toBe('HP')
    expect(statMeta('HIT')).toBeNull()
  })

  it('百分比去掉多余 0,平铺值取整', () => {
    expect(percentText(1250)).toBe('12.5%')
    expect(percentText(2000)).toBe('20%')
    expect(percentText(0)).toBe('0%')
    expect(statValueText('CRIT', 1250)).toBe('12.5%')
    expect(statValueText('HP', 320)).toBe('320')
  })

  it('按组切开只留正数项,空组不返回', () => {
    const blocks = groupedStats({ HP: 320, ATK: 48, LIFESTEAL: 250, XP_BONUS: 0 })
    expect(blocks.map((block) => block.group)).toEqual(['BASE', 'OFFENSE', 'DEFENSE'])
    expect(blocks[0].rows).toEqual([{ id: 'HP', bp: false, value: 320, text: '320' }])
    expect(blocks[1].rows.map((row) => row.id)).toEqual(['ATK'])
    expect(blocks[2].rows[0]).toMatchObject({ id: 'LIFESTEAL', text: '2.5%' })
    expect(groupedStats(undefined)).toEqual([])
  })

  it('招牌属性按目录顺序取前 n 项,负值与 0 跳过', () => {
    expect(topStats({ ATK: 48, HP: 320, MP: 12 }, 2).map((row) => row.id)).toEqual(['HP', 'MP'])
    expect(topStats({ ATK: 48, DEF: 0 }, 3)).toEqual([{ id: 'ATK', bp: false, value: 48, text: '48' }])
    expect(topStats(null)).toEqual([])
  })

  it('i18n 键名统一小写', () => {
    expect(statKey('HP_REGEN')).toBe('games.homestead.stat.hp_regen')
    expect(statKey('')).toBe('games.homestead.stat.')
  })
})
