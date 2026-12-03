import { describe, expect, it } from 'vitest'
import { buildRegions } from './workRegions'

const LEVELS = [1, 13, 25, 37, 50, 62, 75, 88, 100]
const zone = (skill, tier, name) => ({
  code: `ZONE_${skill}_T${tier}`,
  skill,
  tier,
  name,
  level: LEVELS[tier - 1],
  zone: true,
  state: 'READY',
})
const work = (code, level, extra = {}) => ({ code, name: code, level, state: 'READY', ...extra })

describe('buildRegions', () => {
  it('按阶位分块,同阶工作进本地区,地区动作排在最后', () => {
    const rows = [work('A1', 1), work('B1', 1), work('A2', 13), work('R120', 120), zone('WOOD', 1, '桑树坡'), zone('WOOD', 2, '枣木林')]
    const regions = buildRegions(rows)
    expect(regions.map((group) => group.name)).toEqual(['桑树坡', '枣木林'])
    // 目录行要按技能取图标、按地区档位标注等级
    expect(regions.map((group) => [group.skill, group.tier, group.level])).toEqual([
      ['WOOD', 1, 1],
      ['WOOD', 2, 13],
    ])
    expect(regions[0].rows.map((row) => row.code)).toEqual(['A1', 'B1'])
    expect(regions[1].rows.map((row) => row.code)).toEqual(['A2', 'R120'])
    expect(regions.map((group) => [...group.rows, group.zone].at(-1).zone)).toEqual([true, true])
  })

  it('没有地区动作时返回空数组(退回平铺瓦片)', () => {
    expect(buildRegions([work('A1', 1)])).toEqual([])
  })

  it('锁定地区以地区动作的状态为准', () => {
    const regions = buildRegions([{ ...zone('WOOD', 1, '桑树坡'), state: 'LOCKED' }])
    expect(regions[0].locked).toBe(true)
  })
})
