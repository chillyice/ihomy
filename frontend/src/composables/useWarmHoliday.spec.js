import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { publicApi, scheduleApi } from '@/api'
import { recordActivityWrite } from '@/api/activity'
import { ownEvents, familyHoliday, publicHoliday, useWarmHoliday } from './useWarmHoliday'
import { useDayTick } from './useDayTick'

vi.mock('@/api', () => ({ publicApi: { calendar: vi.fn() }, scheduleApi: { categoryEvents: vi.fn() } }))

async function settle() {
  await nextTick()
  await Promise.resolve()
  await nextTick()
}

describe('暖居节日氛围', () => {
  let scope
  const active = ref(true)

  beforeEach(() => {
    active.value = true
    publicApi.calendar.mockReset().mockResolvedValue(null)
    scheduleApi.categoryEvents.mockReset().mockResolvedValue(null)
    vi.useFakeTimers()
    vi.stubGlobal('document', new EventTarget())
    vi.stubGlobal('window', new EventTarget())
    scope = effectScope()
  })
  afterEach(() => {
    scope.stop()
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it.each([2026, 2027])('只在 %i 年当地 12 月 25 日启用，首尾零点都不等下一分钟', (year) => {
    vi.setSystemTime(new Date(year, 11, 24, 23, 59, 59, 850))
    const holiday = scope.run(() => useWarmHoliday(active))
    expect(holiday.value).toBeNull()
    vi.advanceTimersByTime(150)
    expect(holiday.value).toBe('christmas')
    vi.setSystemTime(new Date(year, 11, 25, 23, 59, 59, 999))
    window.dispatchEvent(new Event('pageshow'))
    expect(holiday.value).toBe('christmas')
    vi.advanceTimersByTime(1)
    expect(holiday.value).toBeNull()
  })

  it('首屏和切换主题、离开暖居普通页面都同步更新', () => {
    vi.setSystemTime(new Date(2026, 11, 25, 9))
    const holiday = scope.run(() => useWarmHoliday(active))
    expect(holiday.value).toBe('christmas')
    active.value = false
    expect(holiday.value).toBeNull()
    active.value = true
    expect(holiday.value).toBe('christmas')
  })

  it('手机回到前台时校准日期，不叠加定时器，销毁后不再唤醒', () => {
    vi.setSystemTime(new Date(2026, 10, 25))
    const holiday = scope.run(() => useWarmHoliday(active))
    expect(holiday.value).toBeNull()
    vi.setSystemTime(new Date(2026, 11, 25, 16))
    document.dispatchEvent(new Event('visibilitychange'))
    expect(holiday.value).toBe('christmas')
    expect(vi.getTimerCount()).toBe(1)
    vi.setSystemTime(new Date(2026, 11, 26, 10))
    document.dispatchEvent(new Event('visibilitychange'))
    expect(holiday.value).toBeNull()
    scope.stop()
    document.dispatchEvent(new Event('visibilitychange'))
    window.dispatchEvent(new Event('pageshow'))
    expect(vi.getTimerCount()).toBe(0)
  })

  it('同日检查保持日历引用稳定，跨年后才更换', () => {
    vi.setSystemTime(new Date(2026, 11, 31, 23, 58, 45))
    const { now } = scope.run(() => useDayTick())
    const original = now.value
    vi.advanceTimersByTime(60000)
    expect(now.value).toBe(original)
    vi.advanceTimersByTime(15000)
    expect(now.value).toEqual(new Date(2027, 0, 1))
  })

  it('暖居激活才静默查月历，同月跨日和切换主题复用结果，不按休班角标着色', async () => {
    vi.setSystemTime(new Date(2027, 1, 5, 23, 59, 59, 990))
    active.value = false
    publicApi.calendar.mockResolvedValue({
      month: '2027-02',
      days: [
        { date: '2027-02-05', festivals: ['除夕'] },
        { date: '2027-02-06', festivals: ['春节'] },
        { date: '2027-02-07', holiday: { name: '春节', type: 'HOLIDAY' } },
      ],
    })
    const holiday = scope.run(() => useWarmHoliday(active))
    expect(publicApi.calendar).not.toHaveBeenCalled()
    active.value = true
    await settle()
    expect(publicApi.calendar.mock.calls[0][0]).toBe('2027-02')
    expect(publicApi.calendar.mock.calls[0][1].isBackgroundRead()).toBe(true)
    expect(holiday.value).toBe('reunion')
    vi.advanceTimersByTime(10)
    expect(holiday.value).toBe('spring')
    active.value = false
    await settle()
    expect(holiday.value).toBeNull()
    active.value = true
    await settle()
    expect(holiday.value).toBe('spring')
    vi.setSystemTime(new Date(2027, 1, 7))
    window.dispatchEvent(new Event('pageshow'))
    expect(holiday.value).toBeNull()
    expect(publicApi.calendar).toHaveBeenCalledTimes(1)
  })

  it('跨月后晚到的旧月历不覆盖新月，日历异常不影响圣诞节', async () => {
    const old = Promise.withResolvers()
    publicApi.calendar
      .mockReturnValueOnce(old.promise)
      .mockResolvedValueOnce({
        month: '2027-01',
        days: [{ date: '2027-01-01', festivals: ['元旦'] }],
      })
      .mockRejectedValueOnce(new Error('offline'))
    vi.setSystemTime(new Date(2026, 11, 31, 23, 59, 59, 990))
    const holiday = scope.run(() => useWarmHoliday(active))
    vi.advanceTimersByTime(10)
    await settle()
    expect(holiday.value).toBe('newYear')
    old.resolve({ month: '2026-12', days: [] })
    await settle()
    expect(holiday.value).toBe('newYear')
    vi.setSystemTime(new Date(2027, 11, 25))
    window.dispatchEvent(new Event('pageshow'))
    await settle()
    expect(holiday.value).toBe('christmas')
  })

  it('离线启动后联网补查，已有月历不重复读取', async () => {
    vi.setSystemTime(new Date(2027, 0, 1))
    publicApi.calendar.mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce({
      month: '2027-01',
      days: [{ date: '2027-01-01', festivals: ['元旦'] }],
    })
    const holiday = scope.run(() => useWarmHoliday(active))
    await settle()
    expect(holiday.value).toBeNull()
    window.dispatchEvent(new Event('online'))
    await settle()
    expect(holiday.value).toBe('newYear')
    window.dispatchEvent(new Event('online'))
    await settle()
    expect(publicApi.calendar).toHaveBeenCalledTimes(2)
  })

  it('节气、浮动节日和同一天多个节日沿用月历口径', () => {
    expect(publicHoliday({ term: '清明' })).toBe('qingming')
    expect(publicHoliday({ term: '冬至' })).toBe('solstice')
    expect(publicHoliday({ term: '雨水' })).toBeNull()
    expect(publicHoliday({ festivals: ['母亲节'] })).toBe('mother')
    expect(publicHoliday({ festivals: ['未收录', '中秋节', '国庆节'] })).toBe('moon')
    expect(publicHoliday({ festivals: ['七夕'] })).toBe('qixi')
  })

  it('家庭主题仅限已加载的自家登录视图，不进游客和分享落地', () => {
    const app = { familyLoaded: true, family: { id: 1 }, stats: { upcomingEvents: [] } }
    const user = { isLoggedIn: true, userInfo: { familyId: '1' } }
    expect(ownEvents(app, user, {})).toBe(app.stats.upcomingEvents)
    expect(ownEvents(app, { ...user, isLoggedIn: false }, {})).toBeNull()
    expect(ownEvents(app, user, { hid: 'friend' })).toBeNull()
    expect(ownEvents(app, user, { home_id: 1 })).toBeNull()
    expect(ownEvents({ ...app, familyLoaded: false }, user, {})).toBeNull()
    expect(ownEvents({ ...app, family: { id: 2 } }, user, {})).toBeNull()
  })

  it.each([
    ['爸妈结婚纪念日', 'birthday', 'wedding'],
    ['毕业日', 'birthday', 'graduation'],
    ['小满生日', 'anniversary', 'birthday'],
    ['大宝', 'birthday', 'birthday'],
    ['相恋周年', 'anniversary', 'love'],
    ['乔迁新居', 'anniversary', 'home'],
    ['Our wedding anniversary', 'anniversary', 'wedding'],
    ['Graduation Day', 'anniversary', 'graduation'],
    ['回国纪念日', 'anniversary', 'anniversary'],
    ['奶奶逝世纪念日', 'birthday', null],
    ['月初交租', 'anniversary', null],
  ])('按日期和名称识别 %s', (label, type, expected) => {
    const date = '2027-01-01'
    expect(familyHoliday([{ label, type, date, calendar: 'LUNAR', days: 1 }], date)).toBe(expected)
  })

  it('同日家庭主题优先，忽略共享和往日记录；写入、删除后更新，切家不接收旧请求', async () => {
    vi.setSystemTime(new Date(2026, 11, 25))
    const date = '2026-12-25'
    const birthday = { date, label: '生日' }
    const wedding = { date, label: '结婚纪念日' }
    const family = ref([birthday, wedding])
    const holiday = scope.run(() => useWarmHoliday(active, family))
    expect(holiday.value).toBe('wedding')
    family.value = [{ ...wedding, readOnly: true }, birthday]
    expect(holiday.value).toBe('birthday')
    family.value = [
      { ...wedding, sharedFrom: {} },
      { ...birthday, date: '2026-12-24', days: 0 },
    ]
    expect(holiday.value).toBe('christmas')
    scheduleApi.categoryEvents.mockResolvedValueOnce({ days: { [date]: [{ date, title: '毕业日', members: ['家人'] }] } })
    recordActivityWrite({ method: 'post', url: '/anniversary' })
    await settle()
    expect(holiday.value).toBe('graduation')
    scheduleApi.categoryEvents.mockResolvedValueOnce({ days: {} })
    recordActivityWrite({ method: 'delete', url: '/anniversary/1' })
    await settle()
    expect(holiday.value).toBe('christmas')
    const old = Promise.withResolvers()
    scheduleApi.categoryEvents.mockReturnValueOnce(old.promise)
    recordActivityWrite({ method: 'put', url: '/anniversary/2' })
    await nextTick()
    family.value = null
    await nextTick()
    old.resolve({ days: { [date]: [birthday] } })
    await settle()
    expect(holiday.value).toBe('christmas')
  })

  it('首页三条摘要已满时补查，跨日清掉昨日主题', async () => {
    vi.setSystemTime(new Date(2026, 11, 25, 23, 59, 59, 990))
    const date = '2026-12-25'
    const rows = ref(Array.from({ length: 3 }, () => ({ date, readOnly: true })))
    scheduleApi.categoryEvents.mockResolvedValueOnce({ days: { [date]: [{ date, title: '结婚纪念日' }] } })
    const holiday = scope.run(() => useWarmHoliday(active, rows))
    await settle()
    expect(holiday.value).toBe('wedding')
    vi.advanceTimersByTime(10)
    expect(holiday.value).toBeNull()
    await settle()
    expect(scheduleApi.categoryEvents).toHaveBeenCalledTimes(2)
  })
})
