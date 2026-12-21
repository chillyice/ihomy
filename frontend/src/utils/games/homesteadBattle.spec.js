import { describe, expect, it } from 'vitest'
import {
  EVENT_KIND,
  battleBudget,
  projectedHp,
  battlePatterns,
  battleTotals,
  battleSession,
  formationCells,
  frameDuration,
  hitSide,
  ratio,
  skillTable,
  slotOrder,
  waveCasts,
  waveCount,
  waveFoes,
  waveFrames,
  waveRecovery,
  waveStartBars,
  campaignRounds,
  replayPosition,
} from './homesteadBattle'

const content = {
  battleSkills: [
    { code: 'COMMON_STRIKE', type: 'ATTACK', cdTurns: 2, castMs: 2600, name: '奋力一击' },
    { code: 'COMMON_HEAL', type: 'HEAL', cdTurns: 4, castMs: 1200, name: '疗伤' },
  ],
  battleMonsterSkills: [{ code: 'MON_HEAVY', type: 'ATTACK', cdTurns: 3, castMs: 3200, name: '重击' }],
}

const table = skillTable(content)

it('水囊在读条前或扣蓝后触发，只缩短该次技能冷却，前摇按回放时长展示', () => {
  const skills = new Map([['S', { code: 'S', type: 'ATTACK', cdMs: 10000, castMs: 2000 }]])
  const drink = [1, 0, EVENT_KIND.RESTORE_MP, 'S', 16, 100, 26, 900]
  const cast = [1, 0, EVENT_KIND.CAST, 'S', 1900, 100, 10, 900]
  for (const pair of [
    [drink, cast],
    [cast, drink],
  ]) {
    const events = [...pair, [1, 0, EVENT_KIND.SKILL, 'S', 5, 100, 10, 2800], [2, 0, EVENT_KIND.SKILL, 'S', 6, 100, 9, 15000]]
    const frames = waveFrames({ events }, skills)
    expect(frames[1].casting[0].duration).toBe(1900)
    expect(frames[2].cds.S).toBe(9)
    expect(frames[3].cds.S).toBe(10)
    const geared = waveFrames({ events, cooldownBp: 2000 }, skills)
    expect(geared[2].cds.S).toBe(8)
    expect(geared[3].cds.S).toBe(8)
    const interrupted = waveFrames({ cooldownBp: 2000, events: [...pair, [1, 0, EVENT_KIND.INTERRUPT, 'S', 0, 100, 10, 1600]] }, skills)
    expect(interrupted[2].cds.S).toBe(9)
  }
})

it('水囊急饮只回法力，不算出招、攻击或施法；每波只汇总真实生效的补给', () => {
  const report = {
    mp0: 12,
    ehp0: 70,
    events: [[1, 0, 11, '', 9, 100, 21, 4000]],
    recovery: { foodHp: 0, drinkMp: 9, regenHp: 18, regenMp: 6 },
  }
  const [frame] = waveFrames(report, table)
  expect(frame.kind).toBe(EVENT_KIND.RESTORE_MP)
  expect(frame.you).toEqual({ hp: 100, mp: 21 })
  expect(frame.foe.hp).toBe(70)
  expect(hitSide(frame)).toBeNull()
  expect(waveCasts(report)).toEqual([])
  const t = (key, { n }) => key.split('.').at(-1) + '+' + n
  expect(waveRecovery(report, t)).toBe('drinkMp+9 · regenHp+18 · regenMp+6')
  expect(waveRecovery({}, t)).toBe('')
})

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

describe('整轮图样', () => {
  const map = { code: 'HUNT_4', tier: 4, boss: 'HUNT_BOSS_4' }
  const rates = { clear: { HUNT_4: { NORMAL: 15000, HARD: 21000 } }, pattern: 20000, special: 30000, cap: 40000 }
  const base = { map, rates, grade: { code: 'NORMAL', hp_bp: 10000 } }
  it('按服务器提供的地图池和配装计算，一级图没有合格装备就不显示', () => {
    expect(battlePatterns({ ...base, map: { code: 'HUNT_1', tier: 1, boss: 'HUNT_BOSS_1' } })).toEqual([])
    expect(battlePatterns({ ...base, rareBp: 1000 })).toEqual([
      { kind: 'clearPool', ppm: 16500 },
      { kind: 'openingPlan', ppm: 20000 },
    ])
    expect(battlePatterns({ ...base, rareBp: 25000 })[0].ppm).toBe(40000)
  })
  it('折锋刀第五胜或指定困难首领可抽，已学图样不重复列出', () => {
    expect(battlePatterns({ ...base, progress: 3 })).toHaveLength(2)
    expect(battlePatterns({ ...base, progress: 4 }).at(-1)).toEqual({ kind: 'foldPlan', ppm: 30000 })
    expect(battlePatterns({ ...base, grade: { code: 'HARD', hp_bp: 15000 } })).toHaveLength(3)
    expect(battlePatterns({ ...base, progress: 5, learned: ['BP_BLADE_OPEN', 'BP_BLADE_FOLD'] })).toEqual([
      { kind: 'clearPool', ppm: 15000 },
    ])
  })
})
describe('备战费用', () => {
  it('按轮预估多次挑战总费，当前铜板不足时不预支奖励', () => {
    expect(battleBudget(240, '5', 771)).toEqual({ total: 1200, affordable: 3, short: true })
    expect(battleBudget(240, '5', 1200)).toEqual({ total: 1200, affordable: 5, short: false })
  })
  it('免费单挑、单次、不限次和无效输入均不显示总价', () => {
    for (const n of ['', 1, 0, -1, 'abc', 3.2, 10000]) expect(battleBudget(45, n, 300)).toBeNull()
    expect(battleBudget(0, 100, 0)).toBeNull()
  })
})
describe('出战前气血', () => {
  it('复活只在到点后展示，配装只改变上限，不白送治疗', () => {
    const snapshot = Object.freeze({ hp: 0, maxHp: 170, reviveHp: 170, reviveAt: 9000 })
    expect(projectedHp(snapshot, 8999)).toBe(0)
    expect(projectedHp(snapshot, 9000)).toBe(170)
    expect(projectedHp(snapshot, 9001, 110)).toBe(110)
    expect(projectedHp({ hp: 37, maxHp: 110, reviveAt: 0 }, 12000, 170)).toBe(37)
    expect(projectedHp(null, 0)).toBe(0)
  })
})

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

  it('按服务端时间间隔回放，旧档每条间隔 650ms', () => {
    const rows = waveFrames(wave, table)
    expect(rows.map((row) => row.atMs)).toEqual([0, 650, 1300, 1950, 2600])
    expect(frameDuration(rows[0], rows[1])).toBe(650)
    const timed = waveFrames(
      {
        ...wave,
        events: [
          [0, 0, EVENT_KIND.CAST, 'COMMON_STRIKE', 2300, 100, 50, 900],
          [0, 0, EVENT_KIND.INTERRUPT, 'COMMON_STRIKE', 1000, 100, 50, 1900],
          [0, 0, EVENT_KIND.CONTROL, 'STUN', 2500, 100, 50, 1900],
        ],
      },
      table,
    )
    expect(timed[0].casting[0].duration).toBe(2300)
    expect(timed[1].casting[0]).toBeNull()
    expect(frameDuration(timed[0], timed[1])).toBe(1000)
    expect(frameDuration(timed[1], timed[2])).toBe(0)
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

  it('解控后已停的冷却按实际冻结时间续走', () => {
    const skills = new Map(table)
    skills.set('COMMON_CLEANSE', { cdMs: 4000, effects: [{ stat: 'CLEANSE' }] })
    const frames = waveFrames(
      {
        events: [
          [0, 0, EVENT_KIND.SKILL, 'COMMON_STRIKE', 20, 100, 10, 1000],
          [1, 0, EVENT_KIND.CONTROL, 'STUN', 2500, 100, 10, 1500],
          [2, 0, EVENT_KIND.BUFF, 'COMMON_CLEANSE', 0, 100, 0, 1500],
        ],
      },
      skills,
    )
    expect(frames[1].cds.COMMON_STRIKE).toBe(4)
    expect(frames[2].cds.COMMON_STRIKE).toBe(2)
    expect(frames[2].cds.COMMON_CLEANSE).toBe(4)
  })

  it('整场合计汇总波数、胜场与输出承伤', () => {
    const battle = {
      waves: [
        { won: true, damage: 40, taken: 10, turns: 5 },
        { won: false, damage: 2, taken: 30, turns: 7 },
      ],
    }
    expect(battleTotals(battle)).toEqual({ waves: 2, wins: 1, damage: 42, taken: 40, turns: 12, durationMs: 0, won: false })
    expect(battleTotals(null)).toEqual({ waves: 0, wins: 0, damage: 0, taken: 0, turns: 0, durationMs: 0, won: false })
  })
})

/** 带服务端时间戳的一波:玩家施法 1000~1800、双方交替出手、中间夹一跳持续伤害 */
const timedWave = {
  events: [
    [0, 0, EVENT_KIND.CAST, 'COMMON_STRIKE', 800, 100, 60, 1000],
    [0, 1, EVENT_KIND.BASIC, '', 3, 97, 60, 1500],
    [0, 0, EVENT_KIND.SKILL, 'COMMON_STRIKE', 10, 100, 52, 1800],
    [0, 0, EVENT_KIND.DOT, 'COMMON_STRIKE', 2, 100, 52, 2000],
    [1, 1, EVENT_KIND.BASIC, '', 3, 94, 60, 2500],
    [2, 0, EVENT_KIND.BASIC, '', 4, 100, 52, 3000],
    [2, 0, EVENT_KIND.END, '', 1, 100, 52, 3200],
  ],
}

describe('homesteadBattle 连续读条', () => {
  it('开场从 0 读到双方各自的第一个动作', () => {
    expect(waveStartBars(timedWave)).toEqual([
      { key: '0:init', ms: 1000 },
      { key: '1:init', ms: 1500 },
    ])
    expect(waveStartBars(wave)).toEqual([null, { key: '1:init', ms: 650 }])
    expect(waveStartBars(null)).toEqual([null, null])
  })

  it('双方读条各走各的:一方出手不影响另一方的读条段', () => {
    const frames = waveFrames(timedWave, table)
    expect(frames[0].bars).toEqual([
      { key: '0:0', ms: 800 },
      { key: '1:init', ms: 1500 },
    ])
    // 敌人 1500 出手时,玩家仍在同一段施法读条里
    expect(frames[1].bars[0]).toEqual({ key: '0:0', ms: 800 })
    expect(frames[1].bars[1]).toEqual({ key: '1:0', ms: 1000 })
    // 施法完成那一帧立刻接上下一段(触发间隔),敌人那段不受影响
    expect(frames[2].bars[0]).toEqual({ key: '0:1', ms: 1200 })
    expect(frames[2].bars[1]).toEqual({ key: '1:0', ms: 1000 })
  })

  it('持续伤害/控场不重置读条,下一次动作不存在时该侧不读', () => {
    const frames = waveFrames(timedWave, table)
    expect(frames[3].kind).toBe(EVENT_KIND.DOT)
    expect(frames[3].bars[0]).toEqual(frames[2].bars[0])
    expect(frames[3].bars[1]).toEqual(frames[2].bars[1])
    expect(frames[4].bars[1]).toBeNull()
    expect(frames.at(-1).bars).toEqual([null, null])
  })
})

describe('homesteadBattle 九宫格', () => {
  const multiWave = {
    hp0: 100,
    hpMax: 120,
    mp0: 60,
    mpMax: 60,
    emp0: 20,
    empMax: 20,
    foes: [
      { code: 'RAT', name: '田鼠', slot: 3, hp0: 40, hpMax: 40, boss: false },
      { code: 'WOLF', name: '野狼', slot: 5, hp0: 60, hpMax: 60, boss: true },
    ],
    events: [
      { turn: 1, actor: 0, kind: EVENT_KIND.BASIC, skill: '', value: 25, hp: 100, mp: 60, atMs: 650, hits: [{ slot: 3, v: 25, hp: 15 }] },
      {
        turn: 1,
        actor: 0,
        kind: EVENT_KIND.SKILL,
        skill: 'COMMON_STRIKE',
        value: 20,
        hp: 100,
        mp: 48,
        atMs: 900,
        hits: [{ slot: 5, v: 20, hp: 40 }],
      },
    ],
  }

  it('九宫格按 slot 落位,空位保留 null', () => {
    const cells = formationCells(waveFoes(multiWave))
    expect(cells).toHaveLength(9)
    expect(cells[3].foe.code).toBe('RAT')
    expect(cells[5].foe).toMatchObject({ code: 'WOLF', boss: true })
    expect(cells.filter((cell) => cell.foe)).toHaveLength(2)
    expect(cells[0].foe).toBeNull()
    expect(formationCells(null).every((cell) => cell.foe === null)).toBe(true)
  })

  it('首击前后保留领阵与随从的身份，同名怪也按原始出场顺序区分', () => {
    const group = { ...multiWave, foes: multiWave.foes.map((foe, i) => ({ ...foe, boss: false, code: 'RAT', slot: i ? 3 : 5 })) }
    for (const roster of [waveFoes(group), ...waveFrames(group, table).map((frame) => frame.foes)]) {
      const cells = formationCells(roster)
      expect(cells[5].foe.index).toBe(0)
      expect(cells[3].foe.index).toBe(1)
    }
  })

  it('单挑/旧日志合成中宫一格,多怪按 foes 逐格', () => {
    expect(waveFoes(multiWave)).toHaveLength(2)
    const legacy = waveFoes(wave)
    expect(legacy).toHaveLength(1)
    expect(legacy[0].slot).toBe(4)
    expect(waveCount(multiWave)).toBe(2)
    expect(waveCount(wave)).toBe(1)
  })

  it('逐格血量取命中目标的剩余血量,合计血条按格相加', () => {
    const frames = waveFrames(multiWave, table)
    expect(frames[0].foes.find((foe) => foe.slot === 3)).toMatchObject({ hp: 15, hit: 25 })
    expect(frames[0].foes.find((foe) => foe.slot === 5)).toMatchObject({ hp: 60, hit: 0 })
    expect(frames[0].foe.hp).toBe(75)
    expect(frames[1].foes.find((foe) => foe.slot === 5)).toMatchObject({ hp: 40, hit: 20 })
    expect(frames[1].foe.hp).toBe(55)
  })

  it('站位顺序列优先、列内自上而下', () => {
    expect([0, 1, 2, 3, 4, 5, 6, 7, 8].map(slotOrder)).toEqual([0, 3, 6, 1, 4, 7, 2, 5, 8])
  })
})

describe('战场回放与结算时点', () => {
  it('收到服务端结算后不提前公布结果，旧回放和重复结束事件不串入下一轮', () => {
    const ledger = battleSession()
    const report = {
      won: true,
      waves: [{}],
      xp: 47,
      loot: { FEATHER: 1 },
      consumed: { MEAL: 1 },
      professionXp: { MELEE: 7 },
      blueprints: ['BP'],
    }
    ledger.receive(report, 'b1', ['STRIKE'])
    expect(ledger.result).toMatchObject({ rounds: 0, wins: 0, xp: 0, loot: {} })
    expect(ledger.reveal('b0')).toBeNull()
    expect(ledger.reveal('b1')).toEqual({ report, levelUps: ['STRIKE'] })
    expect(ledger.reveal('b1')).toBeNull()
    ledger.receive({ ...report, won: false, xp: 0, loot: {} }, 'b2')
    expect(ledger.reveal('b1')).toBeNull()
    expect(ledger.result).toMatchObject({ rounds: 1, wins: 1, xp: 47, loot: { FEATHER: 1 } })
    ledger.reveal('b2')
    expect(ledger.result).toEqual({
      rounds: 2,
      wins: 1,
      waves: 2,
      xp: 47,
      coins: 0,
      loot: { FEATHER: 1 },
      consumed: { MEAL: 2 },
      professionXp: { MELEE: 14 },
      blueprints: ['BP'],
    })
  })
  it('无回放或手动停止也能核对已到账的收获，不带进下一批', () => {
    const ledger = battleSession()
    ledger.receive({ won: true, coins: 21 }, 'old')
    expect(ledger.reveal().report.coins).toBe(21)
    ledger.receive({ won: false })
    ledger.reveal()
    expect(ledger.result).toMatchObject({ rounds: 2, wins: 1, coins: 21 })
    expect(battleSession().result.rounds).toBe(0)
  })
})

describe('玩家与每格敌人的出手时钟', () => {
  const base = {
    playerReadyAtMs: 2400,
    hp0: 100,
    foes: [
      { slot: 1, hp0: 50, readyAtMs: 1600 },
      { slot: 5, hp0: 60, readyAtMs: 2800 },
    ],
  }
  it('首击前就有进度，其他格和受击者的普攻、读条互不重置', () => {
    const [a, b, c, d] = waveFrames({
      ...base,
      events: [
        { actor: 1, actorSlot: 1, kind: 0, atMs: 1600, nextAtMs: 3200, value: 5, hp: 110 },
        { actor: 0, actorSlot: -1, kind: 9, atMs: 2400, nextAtMs: 4000, skill: 'HUNT_AIM', value: 1600, hp: 95 },
        { actor: 1, actorSlot: 5, kind: 0, atMs: 2800, nextAtMs: 5600, value: 3, hp: 110 },
        { actor: 1, actorSlot: 1, kind: 0, atMs: 3200, nextAtMs: 4800, value: 6, hp: 110 },
      ],
    })
    expect(waveStartBars({ ...base, foes: base.foes.slice(0, 1) }).map((row) => row.ms)).toEqual([2400, 1600])
    expect(a.bars[0]).toEqual(waveStartBars(base)[0])
    expect(a.foes[1].bar.end).toBe(2800)
    expect(b.bars[0]).toBe(d.bars[0])
    expect(c.foes[1].bar).toBe(d.foes[1].bar)
    expect(c.foes[0].bar).toBe(a.foes[0].bar)
    expect(d.foes[0].bar.end).toBe(4800)
    expect(d.you.hp).toBe(86)
  })
  it('读条只暂停受控那一格，击杀后清空，结束同时停条', () => {
    const [a, b, c] = waveFrames({
      ...base,
      events: [
        { actor: 1, actorSlot: 1, kind: 8, skill: 'STUN', atMs: 800, nextAtMs: 2800, value: 1200, hp: 110 },
        { actor: 0, actorSlot: -1, kind: 0, atMs: 2400, nextAtMs: 4800, hp: 100, hits: [{ slot: 1, v: 60, hp: 0 }] },
        { actor: 0, actorSlot: -1, kind: 7, atMs: 3000, hp: 100 },
      ],
    })
    expect(a.foes[0].bar).toMatchObject({ from: 0.5, delay: 1200, ms: 800 })
    expect(b.foes[0].bar).toBeNull()
    expect(a.foes[1].bar).toBe(b.foes[1].bar)
    expect(c.bars).toEqual([null, null])
    expect(c.foes.every((foe) => !foe.bar)).toBe(true)
  })
  it('重新进入仅追上当前委托的已结算轮次，跨波从正确位置播放', () => {
    const job = { region: 'HUNT_1', monster: 'HUNT_RABBIT', done: 2 }
    const campaign = {
      reports: [4, 3, 2, 1].map((sequence) => ({ region: job.region, target: sequence === 3 ? 'OTHER' : job.monster, sequence })),
    }
    expect(campaignRounds(campaign, job).map((r) => r.sequence)).toEqual([2, 4])
    expect(campaignRounds(campaign, job, 2).map((r) => r.sequence)).toEqual([4])
    expect(campaignRounds(campaign, job, 4)).toHaveLength(0)
    expect(replayPosition([{ durationMs: 1200 }, { durationMs: 3300 }], 2200)).toEqual({ wave: 1, offset: 1000 })
  })
})

it('装备触发不占招式栏，骤雨按服务端给出的毫秒数减冷却', () => {
  const events = [
    { actor: 0, skill: 'HUNT_RAIN', kind: EVENT_KIND.SKILL, atMs: 2000 },
    { actor: 0, skill: 'ART_RAIN', kind: EVENT_KIND.BUFF, value: 2000, atMs: 2000 },
    { actor: 0, skill: 'ART_THUNDER', kind: EVENT_KIND.SKILL, atMs: 2000 },
  ]
  expect(waveCasts({ events })).toEqual(['HUNT_RAIN'])
  const frames = waveFrames({ events }, new Map([['HUNT_RAIN', { cdMs: 7000 }]]))
  expect(frames.at(-1).cds).toEqual({ HUNT_RAIN: 5 })
})
