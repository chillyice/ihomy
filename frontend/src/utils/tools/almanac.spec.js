import { describe, it, expect } from 'vitest'
import {
  MAX_DATE,
  MIN_DATE,
  almanacHourIndex,
  buildAlmanac,
  clampDate,
  formatSolarDate,
  isAlmanacDate,
  shiftDate,
  solarTermDate,
  todayDate,
} from './almanac'

describe('日期基础', () => {
  it('日期加减与范围夹取', () => {
    expect(shiftDate('2026-12-25', 1)).toBe('2026-12-26')
    expect(shiftDate('2026-01-01', -1)).toBe('2025-12-31')
    expect(shiftDate('2024-02-28', 1)).toBe('2024-02-29')
    expect(clampDate('1800-01-01')).toBe(MIN_DATE)
    expect(clampDate('2200-01-01')).toBe(MAX_DATE)
    expect(clampDate('2026-12-25')).toBe('2026-12-25')
    expect(todayDate(new Date(2026, 11, 25, 0, 30))).toBe('2026-12-25')
  })

  it('公历日期与星期按语言格式化', () => {
    expect(formatSolarDate('2026-12-25', 'zh-CN')).toEqual({ date: '2026年12月25日', weekday: '星期五' })
    expect(formatSolarDate('2026-12-25', 'en')).toEqual({ date: 'December 25, 2026', weekday: 'Friday' })
  })

  it('日历链接只接受支持范围内的单个真实日期', () => {
    for (const date of [MIN_DATE, '2024-02-29', '2026-12-26', MAX_DATE]) {
      expect(isAlmanacDate(date)).toBe(true)
      expect(buildAlmanac(date).date).toBe(date)
    }
    for (const invalid of [undefined, null, ['2026-12-26'], '2026-2-2', '2026-02-29', '2026-13-01', '1899-12-31', '2101-01-01']) {
      expect(isAlmanacDate(invalid)).toBe(false)
    }
  })

  it('时辰每逢奇数整点交替，子时跨零点', () => {
    const { hours } = buildAlmanac('2026-12-26')
    const branches = Array.from({ length: 24 }, (_, hour) => hours[almanacHourIndex(hour)].branch)
    expect(branches.join('')).toBe('子丑丑寅寅卯卯辰辰巳巳午午未未申申酉酉戌戌亥亥子')
  })
})

describe('农历', () => {
  it('已知春节与闰月', () => {
    expect(buildAlmanac('2024-02-10').lunar).toMatchObject({
      month: 1,
      day: 1,
      text: '正月初一',
      leap: false,
      yearGanZhi: '甲辰',
      zodiac: '龙',
    })
    expect(buildAlmanac('2025-01-29').lunar).toMatchObject({ month: 1, day: 1, text: '正月初一', yearGanZhi: '乙巳', zodiac: '蛇' })
    expect(buildAlmanac('2026-02-17').lunar).toMatchObject({ month: 1, day: 1, text: '正月初一', yearGanZhi: '丙午', zodiac: '马' })
    expect(buildAlmanac('2025-07-25').lunar).toMatchObject({ month: 6, day: 1, text: '闰六月初一', leap: true })
    expect(buildAlmanac('2026-12-25').lunar).toMatchObject({ month: 11, day: 17, text: '冬月十七' })
  })

  it('农历与公历节日、除夕', () => {
    expect(buildAlmanac('2024-02-10').festivals).toContain('春节')
    expect(buildAlmanac('2025-01-28').festivals).toContain('除夕')
    expect(buildAlmanac('2025-07-25').festivals).not.toContain('春节')
    expect(buildAlmanac('2026-02-10').festivals).toContain('小年')
  })

  it('公历固定与浮动节日', () => {
    expect(buildAlmanac('2026-12-25').festivals).toEqual(['圣诞节'])
    expect(buildAlmanac('2026-12-24').festivals).toEqual(['平安夜'])
    expect(buildAlmanac('2026-01-01').festivals).toEqual(['元旦'])
    expect(buildAlmanac('2026-10-01').festivals).toEqual(['国庆节'])
    // 2026 母亲节=5/10、父亲节=6/21、感恩节=11/26
    expect(buildAlmanac('2026-05-10').festivals).toEqual(['母亲节'])
    expect(buildAlmanac('2026-05-03').festivals).toEqual([])
    expect(buildAlmanac('2026-06-21').festivals).toEqual(['父亲节'])
    expect(buildAlmanac('2026-11-26').festivals).toEqual(['感恩节'])
  })
})

describe('干支与节气', () => {
  it('日柱干支', () => {
    expect(buildAlmanac('2000-01-01').pillars.day).toBe('戊午')
    expect(buildAlmanac('2000-01-07').pillars.day).toBe('甲子')
    expect(buildAlmanac('2024-02-10').pillars).toMatchObject({
      year: '甲辰',
      month: '丙寅',
      day: '甲辰',
      text: '甲辰年 丙寅月 甲辰日',
    })
    expect(buildAlmanac('2026-12-25').pillars).toMatchObject({
      year: '丙午',
      month: '庚子',
      day: '癸酉',
    })
  })

  it('年柱以立春为界,月柱以节气月为界', () => {
    // 2024-02-03 尚未立春,仍属癸卯年乙丑月;02-04 立春后转甲辰年丙寅月
    expect(buildAlmanac('2024-02-03').pillars).toMatchObject({ year: '癸卯', month: '乙丑' })
    expect(buildAlmanac('2024-02-04').pillars).toMatchObject({ year: '甲辰', month: '丙寅' })
    // 2026-02-10 已过立春但未到春节:农历仍乙巳年腊月,四柱年柱已换丙午
    const beforeCny = buildAlmanac('2026-02-10')
    expect(beforeCny.lunar).toMatchObject({ yearGanZhi: '乙巳', text: '腊月廿三' })
    expect(beforeCny.pillars).toMatchObject({ year: '丙午', month: '庚寅' })
  })

  it('节气日期与当日/下一节气', () => {
    expect(solarTermDate(2024, 2)).toMatchObject({ name: '立春', month: 2, day: 4, date: '2024-02-04' })
    expect(solarTermDate(2026, 23)).toMatchObject({ name: '冬至', month: 12, day: 22, date: '2026-12-22' })
    expect(buildAlmanac('2024-02-04').term).toBe('立春')
    expect(buildAlmanac('2026-12-25').term).toBe('')
    expect(buildAlmanac('2026-12-25').nextTerm).toEqual({ name: '小寒', date: '2027-01-05' })
  })
})

describe('黄历信息', () => {
  const day = buildAlmanac('2026-12-25')

  it('建除、值神与宜忌', () => {
    expect(day.jianchu).toBe('收')
    expect(day.dayGod).toEqual({ name: '明堂', auspicious: true })
    expect(day.yi).toContain('祭祀')
    expect(day.ji).toContain('开市')
  })

  it('冲煞、纳音与彭祖百忌', () => {
    expect(day.chong).toEqual({ zodiac: '兔', branch: '卯' })
    expect(day.sha).toBe('东')
    expect(day.nayin).toBe('剑锋金')
    expect(day.pengzu).toEqual(['癸不词讼理弱敌强', '酉不会客醉坐颠狂'])
  })

  it('十二时辰干支与吉凶', () => {
    expect(day.hours).toHaveLength(12)
    expect(day.hours[0]).toEqual({ branch: '子', label: '子时', range: '23:00-01:00', ganZhi: '壬子', god: '司命', lucky: true })
    expect(day.hours.find((hour) => hour.branch === '酉')).toMatchObject({ ganZhi: '辛酉', god: '玉堂', lucky: true })
    expect(day.hours.find((hour) => hour.branch === '丑')).toMatchObject({ god: '勾陈', lucky: false })
    // 黄道六神恰为 6 个吉时
    expect(day.hours.filter((hour) => hour.lucky)).toHaveLength(6)
  })

  it('非法日期与越界日期抛错', () => {
    expect(() => buildAlmanac('2026-02-30')).toThrow()
    expect(() => buildAlmanac('1899-12-31')).toThrow()
    expect(() => buildAlmanac('2101-01-01')).toThrow()
  })
})
