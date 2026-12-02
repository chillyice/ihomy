import { describe, expect, it } from 'vitest'
import {
  ALWAYS,
  MAX_SLOTS,
  learnedSkills,
  moveSkill,
  placeSkill,
  removeSkill,
  sameOrder,
  skillLibrary,
  studyBooks,
  triggerAt,
  withKind,
  withThreshold,
} from './combatSkillBar'

const learned = (code, extra = {}) => ({ code, learned: true, bookQty: 0, ...extra })

describe('combatSkillBar 技能栏编排', () => {
  it('按实际派别展示可用技能、书和被动，共享技能在多个学习清单中只出现一次', () => {
    const melee = learned('M', { school: 'MELEE' })
    const common = learned('C', { school: 'COMMON' })
    const defense = { code: 'D', school: 'DEFENSE', bookQty: 2 }
    const passive = { code: 'P', type: 'PASSIVE', school: 'PASSIVE' }
    expect(
      skillLibrary({
        schools: [{ skills: [common, defense] }, { skills: [melee, common, defense, { code: 'locked', school: 'MAGIC' }] }],
        passives: [passive],
      }),
    ).toEqual([
      ['MELEE', [melee]],
      ['DEFENSE', [defense]],
      ['COMMON', [common]],
      ['PASSIVE', [passive]],
    ])
    expect(skillLibrary(null)).toEqual([])
  })

  it('只把已经学会的技能当作可编排池,背包里没书的未学技能也不露出来', () => {
    const row = { skills: [learned('A'), { code: 'B', learned: false, bookQty: 0 }, { code: 'C', learned: false, bookQty: 2 }] }
    expect(learnedSkills(row).map((one) => one.code)).toEqual(['A'])
    expect(studyBooks(row).map((one) => one.code)).toEqual(['C'])
    expect(learnedSkills({})).toEqual([])
  })

  it('拖进空槽按目标格插入,槽满后新技能放不进去', () => {
    expect(placeSkill([], 'A')).toEqual(['A'])
    expect(placeSkill(['A', 'C'], 'B', 1)).toEqual(['A', 'B', 'C'])
    expect(placeSkill(['A'], 'B', 9)).toEqual(['A', 'B'])
    const full = ['A', 'B', 'C', 'D', 'E']
    expect(placeSkill(full, 'F')).toEqual(full)
    expect(MAX_SLOTS).toBe(5)
  })

  it('拖动栏内技能换位,落点就是目标格', () => {
    expect(moveSkill(['A', 'B', 'C'], 0, 2)).toEqual(['B', 'C', 'A'])
    expect(moveSkill(['A', 'B', 'C'], 2, 0)).toEqual(['C', 'A', 'B'])
    expect(moveSkill(['A', 'B'], 1, 1)).toEqual(['A', 'B'])
    expect(moveSkill(['A', 'B'], -1, 0)).toEqual(['A', 'B'])
    expect(placeSkill(['A', 'B', 'C'], 'A', 2)).toEqual(['B', 'C', 'A'])
  })

  it('移出技能只动目标格,越界不动', () => {
    expect(removeSkill(['A', 'B', 'C'], 1)).toEqual(['A', 'C'])
    expect(removeSkill(['A'], 2)).toEqual(['A'])
  })

  it('触发条件按槽位读取,受控触发只留给解控技能', () => {
    expect(triggerAt([{ kind: 'FOE_BOSS' }], 0)).toEqual({ kind: 'FOE_BOSS' })
    expect(triggerAt([], 0)).toBe(ALWAYS)
    expect(withKind({ value_bp: 5000 }, 'ON_CONTROL', 'COMMON_HEAL')).toEqual(ALWAYS)
    expect(withKind(ALWAYS, 'ON_CONTROL', 'COMMON_CLEANSE')).toEqual({ kind: 'ON_CONTROL', value_bp: null })
    expect(withKind(ALWAYS, 'SELF_HP_BELOW', 'A')).toEqual({ kind: 'SELF_HP_BELOW', value_bp: 5000 })
  })

  it('阈值按百分比折基点并夹在 1%–99%', () => {
    expect(withThreshold({ kind: 'SELF_HP_BELOW' }, '35')).toEqual({ kind: 'SELF_HP_BELOW', value_bp: 3500 })
    expect(withThreshold({ kind: 'SELF_MP_BELOW' }, '0')).toEqual({ kind: 'SELF_MP_BELOW', value_bp: 100 })
    expect(withThreshold({ kind: 'SELF_MP_BELOW' }, '300')).toEqual({ kind: 'SELF_MP_BELOW', value_bp: 9900 })
  })

  it('顺序比较按位对齐', () => {
    expect(sameOrder(['A', 'B'], ['A', 'B'])).toBe(true)
    expect(sameOrder(['A', 'B'], ['B', 'A'])).toBe(false)
    expect(sameOrder(['A'], ['A', 'B'])).toBe(false)
  })
})
