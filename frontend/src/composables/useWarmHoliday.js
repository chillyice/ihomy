import { computed } from 'vue'
import { useDayTick } from './useDayTick'

export const WARM_HOLIDAY_KEY = Symbol('warm-holiday')

// 只认设备当地的公历日期，不跟随光影测试的模拟时间。
export function useWarmHoliday(active) {
  const { now } = useDayTick()
  return computed(() => {
    if (!active.value) return null
    const date = now.value
    if (date.getMonth() === 11 && date.getDate() === 25) return 'christmas'
    return null
  })
}
