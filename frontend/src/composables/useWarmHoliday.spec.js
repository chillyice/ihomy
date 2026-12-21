import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, ref } from 'vue'
import { useWarmHoliday } from './useWarmHoliday'
import { useDayTick } from './useDayTick'

describe('暖居节日氛围', () => {
  let scope
  const active = ref(true)

  beforeEach(() => {
    active.value = true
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
})
