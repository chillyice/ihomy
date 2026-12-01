import { describe, expect, it } from 'vitest'
import {
  CAST_HOLD_MS,
  EVENT_KIND,
  battleTotals,
  castMs,
  frameDuration,
  hitSide,
  ratio,
  skillTable,
  waveCasts,
  waveCount,
  waveFrames,
} from './homesteadBattle'

const content = {
  battleSkills: [
    { code: 'COMMON_STRIKE', type: 'ATTACK', cdTurns: 2, castMs: 2600, name: '奋力一击' },
    { code: 'COMMON_HEAL', type: 'HEAL', cdTurns: 4, castMs: 1200, name: '疗伤' },
  ],
  battleMonsterSkills: [{ code: 'MON_HEAVY', type: 'ATTACK', cdTurns: 3, castMs: 3200, name: '重击' }],
}

const table = skillTable(content)

/** 构造一波:玩家普攻、怪物重击、玩家技能、玩家回血、结算 */
const wave = {
  code: 'HUNT_RABBIT',
  name: '雪兔',
  hp0: 100,
  hpMax: 120,
  mp0: 60,
  mpMax: 60,
  ehp0: 80,
  ehpMax: 80,
  emp0: 20,
  empMax: 20,
  damage: 42,
  taken: 9,
  turns: 3,
  events: [
    [0, 0, EVENT_KIND.BASIC, '', 30, 100, 60],
    [1, 1, EVENT_KIND.SKILL, 'MON_HEAVY', 9, 71, 12],
    [2, 0, EVENT_KIND.SKILL, 'COMMON_STRIKE', 12, 91, 48],
    [2, 0, EVENT_KIND.HEAL, 'COMMON_HEAL', 5, 96, 32],
    [3, 0, EVENT_KIND.END, '', 1, 96, 32],
  ],
}

describe('homesteadBattle 回放帧', () => {
  it('技能表把玩家技能与怪物模板合成一张索引', () => {
    expect(table.size).toBe(3)
    expect(table.get('MON_HEAVY').name).toBe('重击')
    expect(skillTable(null).size).toBe(0)
  })

  it('比例按上限收敛,上限为 0 不除零', () => {
    expect(ratio(30, 120)).toBeCloseTo(0.25)
    expect(ratio(-5, 120)).toBe(0)
    expect(ratio(200, 120)).toBe(1)
    expect(ratio(10, 0)).toBe(0)
  })

  it('伤害归属:普攻/攻击技能按出手方,持续伤害/反伤按事件记录', () => {
    expect(hitSide({ kind: EVENT_KIND.BASIC, actor: 0 }, null)).toBe('foe')
    expect(hitSide({ kind: EVENT_KIND.BASIC, actor: 1 }, null)).toBe('you')
    expect(hitSide({ kind: EVENT_KIND.SKILL, actor: 0 }, { type: 'BUFF' })).toBe(null)
    expect(hitSide({ kind: EVENT_KIND.SKILL, actor: 1 }, table.get('MON_HEAVY'))).toBe('you')
    expect(hitSide({ kind: EVENT_KIND.DOT, actor: 0 }, null)).toBe('foe')
    expect(hitSide({ kind: EVENT_KIND.REFLECT, actor: 0 }, null)).toBe('foe')
  })

  it('逐帧血量蓝量:双方各自以事件里的自身数值为准,对方按伤害扣减', () => {
    const frames = waveFrames(wave, table)
    expect(frames).toHaveLength(5)
    // 第一帧:玩家普攻,敌人掉到 50
    expect(frames[0].you).toEqual({ hp: 100, mp: 60 })
    expect(frames[0].foe.hp).toBe(50)
    // 第二帧:怪物重击,玩家掉到 91,怪物蓝量见底
    expect(frames[1].you.hp).toBe(91)
    expect(frames[1].foe).toEqual({ hp: 71, mp: 12 })
    // 第三帧:玩家技能,敌人掉到 59;第四帧:回血帧玩家生命以事件为准
    expect(frames[2].foe.hp).toBe(59)
    expect(frames[3].you.hp).toBe(96)
    expect(frames[4].kind).toBe(EVENT_KIND.END)
  })

  it('冷却按玩家轮次递减,施放后重置为该技能的 cd_turns', () => {
    const frames = waveFrames(wave, table)
    expect(frames[2].cds.COMMON_STRIKE).toBe(2)
    // 回血帧与技能帧同一回合,冷却不再递减
    expect(frames[3].cds.COMMON_STRIKE).toBe(2)
    // 结算帧是新回合,先 −1
    expect(frames[4].cds.COMMON_STRIKE).toBe(1)
  })

  it('技能栏只列真正施放过的技能,按首次出现排序', () => {
    expect(waveCasts(wave)).toEqual(['MON_HEAVY', 'COMMON_STRIKE', 'COMMON_HEAL'])
    expect(waveCasts({ events: [] })).toEqual([])
  })

  it('读条时长:技能按 cast_ms、普攻给固定档、即时结算不读条', () => {
    const skill = { kind: EVENT_KIND.SKILL, skill: 'COMMON_STRIKE' }
    expect(castMs(skill, table)).toBe(2600)
    expect(castMs({ kind: EVENT_KIND.BASIC, skill: '' }, table)).toBe(800)
    expect(castMs({ kind: EVENT_KIND.DOT, skill: 'COMMON_STRIKE' }, table)).toBe(0)
    expect(castMs({ kind: EVENT_KIND.EAT, skill: '' }, table)).toBe(0)
    expect(castMs({ kind: EVENT_KIND.END, skill: '' }, table)).toBe(0)
    expect(castMs(null, table)).toBe(0)
    // 没有 cast_ms 的老内容与越界值都收敛到 500~5000
    expect(castMs({ kind: EVENT_KIND.SKILL, skill: 'UNKNOWN' }, table)).toBe(1500)
    expect(castMs({ kind: EVENT_KIND.SKILL, skill: 'COMMON_HEAL' }, new Map([['COMMON_HEAL', { castMs: 60 }]]))).toBe(500)
    expect(castMs({ kind: EVENT_KIND.SKILL, skill: 'COMMON_HEAL' }, new Map([['COMMON_HEAL', { castMs: 9000 }]]))).toBe(5000)
  })

  it('帧停留时长按读条结算,收尾留一拍', () => {
    expect(frameDuration({ kind: EVENT_KIND.SKILL, skill: 'COMMON_STRIKE' }, table)).toBe(2600 + CAST_HOLD_MS)
    expect(frameDuration({ kind: EVENT_KIND.BASIC, skill: '' }, table)).toBe(800 + CAST_HOLD_MS)
    expect(frameDuration({ kind: EVENT_KIND.DOT, skill: '' }, table)).toBe(650)
    expect(frameDuration({ kind: EVENT_KIND.END, skill: '' }, table)).toBe(1000)
  })

  it('一波只数按服务端 count,缺省与非法值按 1', () => {
    expect(waveCount({ count: 4 })).toBe(4)
    expect(waveCount({ count: 0 })).toBe(1)
    expect(waveCount({})).toBe(1)
    expect(waveCount(null)).toBe(1)
  })

  it('空日志不产帧', () => {
    expect(waveFrames(null, table)).toEqual([])
    expect(waveFrames({ events: null }, table)).toEqual([])
  })

  it('整场合计汇总波数、胜场与输出承伤', () => {
    const battle = {
      waves: [
        { won: true, damage: 40, taken: 10, turns: 5 },
        { won: false, damage: 2, taken: 30, turns: 7 },
      ],
    }
    expect(battleTotals(battle)).toEqual({ waves: 2, wins: 1, damage: 42, taken: 40, turns: 12, won: false })
    expect(battleTotals(null)).toEqual({ waves: 0, wins: 0, damage: 0, taken: 0, turns: 0, won: false })
  })
})
