import { describe, it, expect } from 'vitest'
import { WORLD_CITIES, WORLD_REGIONS, citiesByRegion, formatOffset, formatZoneTime, localTimeZone, offsetMinutes } from './worldTime'

// 2026-01-01T00:00:00Z(周四),多时区跨日与偏移都好核对
const NEW_YEAR = Date.UTC(2026, 0, 1, 0, 0, 0, 0)

describe('偏移格式化', () => {
  it('整点、半点与零偏移', () => {
    expect(formatOffset(0)).toBe('UTC')
    expect(formatOffset(480)).toBe('UTC+08:00')
    expect(formatOffset(-300)).toBe('UTC-05:00')
    expect(formatOffset(330)).toBe('UTC+05:30')
    expect(formatOffset(-210)).toBe('UTC-03:30')
  })
})

describe('时区时间', () => {
  it('东八区与 UTC', () => {
    expect(formatZoneTime(NEW_YEAR, 'Asia/Shanghai', { locale: 'zh-CN', referenceZone: 'Asia/Shanghai' })).toMatchObject({
      time: '08:00:00',
      date: '2026-01-01',
      weekday: '星期四',
      offsetMinutes: 480,
      offset: 'UTC+08:00',
      dayDiff: 0,
    })
    expect(formatZoneTime(NEW_YEAR, 'UTC', { locale: 'en', referenceZone: 'UTC' })).toMatchObject({
      time: '00:00:00',
      date: '2026-01-01',
      weekday: 'Thursday',
      offsetMinutes: 0,
      offset: 'UTC',
      dayDiff: 0,
    })
  })

  it('西五区跨日:纽约比上海慢 13 小时、日期早一天', () => {
    expect(formatZoneTime(NEW_YEAR, 'America/New_York', { locale: 'en', referenceZone: 'Asia/Shanghai' })).toMatchObject({
      time: '19:00:00',
      date: '2025-12-31',
      weekday: 'Wednesday',
      offsetMinutes: -300,
      offset: 'UTC-05:00',
      dayDiff: -1,
    })
  })

  it('夏令时自动生效', () => {
    const summer = Date.UTC(2026, 6, 1, 12, 0, 0, 0)
    expect(offsetMinutes(summer, 'America/New_York')).toBe(-240)
    expect(offsetMinutes(summer, 'Europe/London')).toBe(60)
    expect(formatZoneTime(summer, 'America/New_York', { locale: 'en', referenceZone: 'UTC' }).time).toBe('08:00:00')
    expect(formatZoneTime(summer, 'Europe/London', { locale: 'en', referenceZone: 'UTC' }).time).toBe('13:00:00')
  })

  it('半小时与 45 分钟偏移时区', () => {
    expect(offsetMinutes(NEW_YEAR, 'Asia/Kolkata')).toBe(330)
    expect(offsetMinutes(NEW_YEAR, 'Asia/Kathmandu')).toBe(345)
  })

  it('非法时区抛出 RangeError', () => {
    expect(() => formatZoneTime(NEW_YEAR, 'Mars/Olympus')).toThrow()
  })
})

describe('城市清单', () => {
  it('城市 id 唯一、区域合法、时区可被 Intl 识别', () => {
    const ids = WORLD_CITIES.map((city) => city.id)
    expect(new Set(ids).size).toBe(ids.length)
    for (const city of WORLD_CITIES) {
      expect(WORLD_REGIONS).toContain(city.region)
      expect(() => formatZoneTime(NEW_YEAR, city.zone)).not.toThrow()
    }
    expect(citiesByRegion().map((group) => group.region)).toEqual(WORLD_REGIONS)
  })

  it('本机时区可读到字符串', () => {
    expect(typeof localTimeZone()).toBe('string')
    expect(localTimeZone().length).toBeGreaterThan(0)
  })
})
