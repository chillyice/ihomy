import { describe, it, expect } from 'vitest'
import { buildMonthGrid } from './scheduleCalendar'
import { groupAgenda, hasAgenda, stepDate, upcomingDays, visibleDates } from './scheduleAgenda'

describe('日历里的安排和私密记录', () => {
  const drink = { kind: 'RECORD', title: '喝水' }
  const meeting = { kind: 'REMINDER', title: '家长会' }
  const done = { kind: 'TASK', done: true }
  const loan = { kind: 'LOAN', readOnly: true }
  const birthday = { kind: 'ANNIVERSARY' }
  it('单独喝水和完成项不显示忙碌标记，到期项按设置显示', () => {
    expect(hasAgenda([drink, drink, done])).toBe(false)
    expect(hasAgenda([loan, drink])).toBe(false)
    expect(hasAgenda([loan, drink], true)).toBe(true)
    expect(hasAgenda([drink, meeting])).toBe(true)
    expect(hasAgenda([{ kind: 'DEVICE_CALENDAR', readOnly: true }])).toBe(true)
    expect(hasAgenda([birthday])).toBe(true)
  })
  it('一天的每条事件只在一组出现，家庭分享仍是日程', () => {
    const shared = { ...meeting, readOnly: true }
    expect(groupAgenda([drink, meeting, done, birthday, shared, loan])).toEqual({
      anniversaries: [birthday],
      schedule: [meeting, shared],
      records: [drink],
      due: [loan],
      done: [done],
    })
  })
  it('未来七天按日期分组，不混入私密记录或完成项', () => {
    const date = '2026-12-26'
    const items = [meeting, birthday, drink, done].map((it) => ({ ...it, date }))
    expect(upcomingDays([...items, { ...meeting, date: '2026-02-31' }])).toEqual({ [date]: items.slice(0, 2) })
  })
})
describe('周月切换', () => {
  it('周跨年，选中日仍保留在七格里', () => {
    const grid = buildMonthGrid(2026, 12)
    const week = visibleDates(grid, '2026-12-31', true)
    expect(week).toHaveLength(7)
    expect(week[0].date).toBe('2026-12-28')
    expect(week[6].date).toBe('2027-01-03')
    expect(visibleDates(grid, '2026-12-31', false)).toBe(grid)
  })
  it('翻周保留星期，翻月按实际月末截断', () => {
    expect(stepDate('2026-12-31', 1, true)).toBe('2027-01-07')
    expect(stepDate('2028-01-31', 1, false)).toBe('2028-02-29')
    expect(stepDate('2026-01-01', -1, false)).toBe('2025-12-01')
  })
})
