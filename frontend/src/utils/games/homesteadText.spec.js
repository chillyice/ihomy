import { describe, expect, it } from 'vitest'
import {
  actionLines,
  bagLines,
  bar,
  carryLines,
  charWidth,
  diffEntry,
  gridLines,
  logLine,
  padWide,
  parseCommand,
  questLines,
  queueLines,
  skillLines,
  textWidth,
  workLines,
} from './homesteadText'

describe('homesteadText 排版纯函数', () => {
  it('全角按两列宽,补齐到目标列数', () => {
    expect(charWidth('a')).toBe(1)
    expect(charWidth('拾')).toBe(2)
    expect(charWidth('，')).toBe(2)
    expect(textWidth('拾柴')).toBe(4)
    expect(textWidth('柴 a')).toBe(4)
    expect(padWide('拾柴', 8)).toBe('拾柴    ')
    expect(padWide('abc', 6)).toBe('abc   ')
    // 已超宽不截断
    expect(padWide('拾柴拾柴拾柴', 4)).toBe('拾柴拾柴拾柴')
  })

  it('进度条按数值算宽度与百分比', () => {
    expect(bar(32, 60, 20)).toBe('[###########---------]  53%')
    expect(bar(60, 60, 20)).toBe('[####################] 100%')
    expect(bar(0, 60, 20)).toBe('[--------------------]   0%')
    expect(bar(5, 0, 10)).toBe('[----------]   0%')
    // 总量为 0 不除零;超量按 100% 封顶
    expect(bar(80, 60, 20)).toBe('[####################] 100%')
  })

  it('技能按组折行,中文名与数字列对齐', () => {
    const lines = skillLines([
      { title: '采集', rows: [{ name: '拾柴', level: 37, xp: 1208, need: 2905 }] },
      { title: '加工', rows: [{ name: 'Cooking', level: 4, xp: 0, need: 100, maxed: true }] },
      { title: '空组', rows: [] },
    ])
    expect(lines[0]).toBe('  采集')
    expect(lines[1]).toBe('    拾柴    Lv37  1208/2905   ' + bar(1208, 2905, 20))
    expect(lines[2]).toBe('  加工')
    expect(lines[3]).toBe('    Cooking MAX  ' + padWide('', 12) + bar(0, 100, 20))
    expect(lines).toHaveLength(4)
  })

  it('当前工作两行:进度行与明细行', () => {
    const lines = workLines({ name: '伐松木', progressText: '32/60s', done: 32, total: 60, detail: '每次 8 秒' })
    expect(lines[0]).toBe('  伐松木          32/60s  ' + bar(32, 60, 20))
    expect(lines[1]).toBe('  每次 8 秒')
    expect(workLines(null)).toEqual([])
    expect(workLines({ name: '发呆', done: 0, total: 0 })).toEqual(['  ' + padWide('发呆', 16) + '  ' + bar(0, 0, 20)])
  })

  it('动作行:序号 / 锁住 / 进行中', () => {
    const lines = actionLines(
      [
        { index: 1, name: '捡松枝', timeText: '3s', xpText: '6xp' },
        { name: '捞阴沉木', timeText: '19s', locked: true, lockedText: '需 62 级' },
        { index: 3, name: '伐松木', timeText: '8s', xpText: '27xp', running: true },
      ],
      { running: '<- 进行中', lockedPrefix: '—— ' },
    )
    expect(lines[0]).toBe('[1] 捡松枝    3s    6xp')
    expect(lines[1]).toBe('[ ] 捞阴沉木  19s   —— 需 62 级')
    expect(lines[2]).toBe('[#] 伐松木    8s    27xp    <- 进行中')
  })

  it('背包一行四个,空背包给破折号', () => {
    expect(bagLines([{ name: '松木', qty: 128 }])).toEqual(['  ' + padWide('松木 x128', 16).trimEnd()])
    expect(bagLines([])).toEqual(['  —'])
    const four = bagLines(
      [1, 2, 3, 4, 5].map((n) => ({ name: '木' + n, qty: n })),
      2,
    )
    expect(four).toHaveLength(3)
    expect(four[0].startsWith('  ')).toBe(true)
  })

  it('随身两行:袋口 + 格位(空格写「空」)', () => {
    const lines = carryLines(
      [
        { label: '食盒', short: '食', cap: 2, slots: [{ slot: 1, name: '溪鱼汤', qty: 2 }] },
        { label: '水囊', short: '饮', cap: 1, slots: [] },
      ],
      { empty: '空', bonusText: '增幅 +4%' },
    )
    expect(lines[0]).toBe('  食盒 1/2   水囊 0/1   增幅 +4%')
    expect(lines.slice(1).join('')).toContain('[食2] 空')
    expect(lines.slice(1).join('')).toContain('[饮1] 空')
    expect(carryLines([])).toEqual([])
  })

  it('未穿戴的行囊显示状态，已有补给仍能按格号卸下', () => {
    const lines = carryLines([
      { label: '食盒', status: '待制作', short: '食', cap: 0, slots: [] },
      { label: '水囊', status: '待穿戴', short: '饮', cap: 0, slots: [{ slot: 1, name: '山泉', qty: 3 }] },
    ])
    expect(lines).toEqual(['  食盒 待制作   水囊 待穿戴', '  [饮1] 山泉 x3'])
  })

  it('定宽单元按行拼接并去掉行尾空格', () => {
    expect(gridLines(['a', 'b'], 2, 4)).toEqual(['  a   b'])
    expect(gridLines([], 2, 4)).toEqual([])
  })

  it('日志行带稀有/升级前缀', () => {
    expect(logLine({ time: '12:04:03', text: '+1 松脂', tone: 'rare' })).toBe('12:04:03  ! +1 松脂')
    expect(logLine({ time: '12:04:11', text: '拾柴 Lv38', tone: 'level' })).toBe('12:04:11  * 拾柴 Lv38')
    expect(logLine({ time: '12:04:11', text: '普通' })).toBe('12:04:11  普通')
    expect(logLine(null)).toBe('')
  })

  it('两次快照之差只记进项,升级单独标出', () => {
    const prev = {
      items: [{ code: 'WOOD', qty: 10 }],
      skills: [{ code: 'WOOD', level: 36, xp: 100 }],
      player: { coins: 100 },
    }
    const next = {
      items: [
        { code: 'WOOD', qty: 18 },
        { code: 'RESIN', qty: 1 },
      ],
      skills: [{ code: 'WOOD', level: 37, xp: 380 }],
      player: { coins: 140 },
    }
    const entry = diffEntry(prev, next, {
      itemName: (code) => (code === 'WOOD' ? '松木' : '松脂'),
      isRare: (code) => code === 'RESIN',
      skillName: () => '拾柴',
      coinUnit: '铜板',
      xpUnit: '经验',
    })
    expect(entry.text).toBe('+8 松木 · +1 松脂 · +280 经验 · +40 铜板 · 拾柴 Lv37')
    expect(entry.tone).toBe('level')
    // 没有任何进项就不落日志
    expect(diffEntry(next, next)).toBeNull()
    expect(diffEntry(null, next)).toBeNull()
    // 稀有但没升级时标 rare
    const rareOnly = diffEntry(
      prev,
      {
        ...prev,
        items: [
          { code: 'WOOD', qty: 10 },
          { code: 'RESIN', qty: 2 },
        ],
      },
      {
        isRare: (code) => code === 'RESIN',
      },
    )
    expect(rareOnly.tone).toBe('rare')
  })

  it('命令解析:买/卖/用/装/卸/做/停', () => {
    expect(parseCommand('')).toBeNull()
    expect(parseCommand('   ')).toBeNull()
    expect(parseCommand('卖 干柴 200')).toMatchObject({ kind: 'SELL', name: '干柴', qty: 200 })
    expect(parseCommand('卖 干柴')).toMatchObject({ kind: 'SELL', name: '干柴', qty: 1 })
    expect(parseCommand('买 松香熏香 10')).toMatchObject({ kind: 'BUY', name: '松香熏香', qty: 10 })
    expect(parseCommand('用 菌菇煲 3')).toMatchObject({ kind: 'USE', name: '菌菇煲', qty: 3 })
    expect(parseCommand('eat 菌菇煲')).toMatchObject({ kind: 'USE', name: '菌菇煲', qty: 1 })
    expect(parseCommand('装 溪鱼汤 2')).toMatchObject({ kind: 'PACK', name: '溪鱼汤', qty: 2 })
    expect(parseCommand('卸 食 1')).toMatchObject({ kind: 'UNPACK', bag: 'FOOD', slot: 1 })
    expect(parseCommand('卸 水囊 3')).toMatchObject({ kind: 'UNPACK', bag: 'DRINK', slot: 3 })
    expect(parseCommand('收工')).toEqual({ kind: 'UNKNOWN', raw: '收工' })
    expect(parseCommand('停')).toEqual({ kind: 'STOP', raw: '停' })
    expect(parseCommand('做 伐松木')).toMatchObject({ kind: 'START', name: '伐松木', qty: 1 })
    // 数量夹到 9999,避免手滑打出一长串
    expect(parseCommand('卖 干柴 99999').qty).toBe(9999)
  })

  it('动作队列只列队头之后,带格数', () => {
    const rows = [
      { name: '拾柴', times: 0, done: 0 },
      { name: '挖矿', times: 20, done: 3 },
      { name: '砍柴', times: 0, done: 0 },
    ]
    expect(queueLines(rows, { title: '动作队列', slots: 5, endless: '一直做' })).toEqual(['  动作队列 3/5  挖矿 3/20 · 砍柴 一直做'])
    // 只有队头(或空数组)时不出这一行
    expect(queueLines([rows[0]], { title: '动作队列', slots: 5 })).toEqual([])
    expect(queueLines([])).toEqual([])
  })

  it('任务行:序号 / 目标 / 进度条 / 状态', () => {
    const lines = questLines([
      { index: 1, name: '交付松木', meta: '30 分', progress: 3, total: 10, note: '进行中' },
      { index: 6, name: '捉虫', meta: '20 分', progress: 0, total: 0, note: '可接取' },
    ])
    expect(lines[0].startsWith('  [ 1] 交付松木')).toBe(true)
    expect(lines[0]).toContain(bar(3, 10, 12))
    expect(lines[0].endsWith('进行中')).toBe(true)
    // 没有目标的格子不画进度条(只有序号带的方括号,没有百分比)
    expect(lines[1]).not.toContain('%')
    expect(lines[1].startsWith('  [ 6] 捉虫')).toBe(true)
    expect(lines[1].endsWith('可接取')).toBe(true)
    expect(questLines([])).toEqual([])
  })
})
