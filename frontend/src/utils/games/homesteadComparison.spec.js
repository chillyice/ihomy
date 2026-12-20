import { describe, it, expect } from 'vitest'
import { compareGear, matchesGearUse, gearPurpose, upgradeCandidates, workSourceRows } from './homesteadComparison'

const skills = ['FORAGE', 'COOKING', 'BREWING', 'CRAFT'].map((code) => ({ code, name: code }))
const t = (key, p) => (key.endsWith('listSep') ? '、' : key.endsWith('bonusCap') ? p.h + 'h' : key.split('.').at(-1))

describe('试穿对比', () => {
  it('不同技能前后完全相同时合并，只展示可见技能，保留百分之一的变化', () => {
    const work = [
      { skill: 'FORAGE', key: 'speedBp', before: 238, after: 253 },
      ...['COOKING', 'BREWING', 'DAIRY'].map((skill) => ({ skill, key: 'speedBp', before: 180, after: 0 })),
      { skill: 'CRAFT', key: 'speedBp', before: 161, after: 0 },
      { skill: 'COOKING', key: 'rareBp', before: 1, after: 2 },
    ]
    const snapshot = { before: { power: 0, stats: { SKILL_DMG: 39 } }, after: { power: 0, stats: { BLOCK: 36 } }, work }
    const result = compareGear(snapshot, skills, [], t)
    expect(result.work.map((row) => [row.name, row.before, row.after, row.text])).toEqual([
      ['FORAGE · speed', '2.38%', '2.53%', '+0.15%'],
      ['COOKING、BREWING · speed', '1.8%', '0%', '-1.8%'],
      ['CRAFT · speed', '1.61%', '0%', '-1.61%'],
      ['COOKING · rare', '0.01%', '0.02%', '+0.01%'],
    ])
    expect(result.combat.map((c) => c.text)).toEqual(expect.arrayContaining(['-0.39%', '+0.36%']))
    expect(result.combat).toHaveLength(2)
  })
  it('全局小时数、战力、套装跨档与不变项', () => {
    const work = skills.map(({ code }) => ({ skill: code, key: 'capHours', before: 24, after: 26 }))
    const sets = ['A', 'B'].map((code) => ({
      code,
      name: code,
      steps: [
        { pieces: 2, text: 'x' },
        { pieces: 4, text: 'y' },
      ],
    }))
    const snapshot = { before: { power: 21, sets: { A: 2, B: 3 } }, after: { power: 0, sets: { A: 1, B: 4 } }, work }
    const result = compareGear(snapshot, skills, sets, t)
    expect(result.work).toMatchObject([{ name: 'cap', text: '+2h' }])
    expect(result.combat).toMatchObject([{ id: 'power', text: '-21' }])
    expect(result.thresholds).toMatchObject([
      { name: 'A', pieces: 2, gained: false },
      { name: 'B', pieces: 4, gained: true },
    ])
    expect(compareGear({ before: {}, after: {} }, skills, sets, t)).toEqual({ work: [], combat: [], thresholds: [] })
  })
  it('同时提升生活和战斗的装备不应被单边筛掉', () => {
    const mixed = { power: 21, workText: '采撷·速度 +1.5%' }
    expect(matchesGearUse(mixed, 'COMBAT')).toBe(true)
    expect(matchesGearUse(mixed, 'LIFE')).toBe(true)
    expect(matchesGearUse({ code: 'WORK_GEAR' }, 'LIFE')).toBe(true)
    expect(matchesGearUse({ code: 'WORK_GEAR', attrsText: '格挡 0.39%' }, 'COMBAT')).toBe(false)
    expect(matchesGearUse({ bagTiers: [1, 2] }, 'COMBAT')).toBe(false)
    expect(matchesGearUse({ weapon: true }, 'LIFE')).toBe(false)
    expect(matchesGearUse(mixed, 'BOTH')).toBe(true)
  })
  it('奖励图样按成品实际属性筛选，不依赖图样来自哪条路线', () => {
    const reward = { code: 'STRAW_HAT', effects: [{ kind: 'SPEED', bp: 150 }], stats: { HP: 60 } }
    expect(gearPurpose(reward)).toBe('both')
    expect(matchesGearUse(reward, 'LIFE')).toBe(true)
    expect(matchesGearUse(reward, 'COMBAT')).toBe(true)
    expect(gearPurpose({ effectText: '速度', stats: { ATK: 0 } })).toBe('life')
    expect(gearPurpose({ slot: 'SKIN', power: 1 })).toBe('life')
    expect(gearPurpose({ code: 'BLADE_OPEN', effects: [], stats: { ATK: 20 } })).toBe('battle')
    expect(matchesGearUse({ code: 'WORK_WOOD_1', stats: { BLOCK: 30 } }, 'BOTH')).toBe(false)
  })
})

it('试穿对比显示角色上限，不重复列出同一项装备数值', () => {
  const snapshot = {
    before: { maxHp: 170, maxMp: 70, stats: { HP: 60 } },
    after: { maxHp: 110, maxMp: 115, stats: { MP: 45 } },
  }
  expect(compareGear(snapshot, skills, [], t).combat.map((r) => [r.name, r.before, r.after, r.text])).toEqual([
    ['maxHp', '170', '110', '-60'],
    ['maxMp', '70', '115', '+45'],
  ])
})

describe('升品消耗', () => {
  it('所有合格装备都可选，排除已占用和异部位品质，最后列出有强化、配装和任务件', () => {
    const base = { id: 1, family: 'WRIST', quality: 'COMMON' }
    const rows = [
      base,
      ...[
        { unique: true },
        { inSavedLoadout: true },
        { enhance: 2 },
        { gemCount: 1 },
        { locked: true },
        { pending: '2d' },
        { wornSlot: 'WRIST' },
        { reservedForMerge: true },
        { quality: 'FINE' },
        { family: 'HEAD' },
      ].map((row, i) => ({ ...base, ...row, id: i + 2 })),
      ...Array.from({ length: 14 }, (_, i) => ({ ...base, id: i + 12 })),
    ]
    expect(upgradeCandidates(rows, base).map((row) => row.id)).toEqual([...Array.from({ length: 14 }, (_, i) => i + 12), 5, 4, 3, 2])
    expect(rows[0]).toBe(base)
    expect(upgradeCandidates(rows, null)).toEqual([])
  })
})

describe('按技能查看增益来源', () => {
  it('按服务端有效值区分实物、套装、工具与场地，不展示零加成或内部编号', () => {
    const rows = workSourceRows(
      {
        'GEAR/vest': { rareBp: 465, sellBonusBp: 473 },
        'GEAR/hat': { speedBp: 0 },
        'SET/farm': { yieldBp: 1 },
        TOOL: { speedBp: 1200 },
        'BUILDING/base': { extraCapHours: 4 },
      },
      { 'GEAR/vest': '坎肩', TOOL: ['石斧'], 'BUILDING/base': '场地' },
      t,
    )
    expect(rows.map((row) => [row.label, row.value])).toEqual([
      ['坎肩', 'rare +4.65%、sell +4.73%'],
      ['GEAR', 'yield +0.01%'],
      ['石斧', 'speed +12%'],
      ['场地', 'cap +4h'],
    ])
    expect(rows.at(-1).building).toBe('base')
  })
})
