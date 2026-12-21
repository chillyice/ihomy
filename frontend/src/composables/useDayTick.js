// 按天变化的「今天」基准:定时器每分钟跑,但只在跨天时替换 Date 引用。
// 下游可能用对象身份做 watch(V11.40 的教训:每分钟 new Date() 会把翻页/滚动顶回起点),
// 所以绝不能每分钟新造 Date;只有 todayStr 变了才换引用。
import { onScopeDispose, ref } from 'vue'
import { todayStr } from '@/utils/date'

/**
 * @param {number} intervalMs 最长检查间隔，默认 60s，临近本地零点时提前唤醒
 * @returns {{ now: import('vue').Ref<Date>, tick: () => void }} now 只在跨天时换新 Date
 */
export function useDayTick(intervalMs = 60000) {
  const now = ref(new Date())
  // 记住上次看到的当地日期。切换时区后，旧 Date 也会按新时区解释。
  let day = todayStr(now.value)
  let timer
  const tick = () => {
    clearTimeout(timer)
    const t = new Date()
    const nextDay = todayStr(t)
    if (nextDay !== day) {
      day = nextDay
      now.value = t
    }
    // 按当地日历取下一天，夏令时切换日不一定有 24 小时。
    const midnight = new Date(t.getFullYear(), t.getMonth(), t.getDate() + 1)
    timer = setTimeout(tick, Math.min(intervalMs, midnight - t))
  }
  tick()
  // 切后台再回来补一次,手机端不会一直停在旧日期
  const onVisible = () => {
    if (!document.hidden) tick()
  }
  document.addEventListener('visibilitychange', onVisible)
  window.addEventListener('pageshow', tick)
  onScopeDispose(() => {
    clearTimeout(timer)
    window.removeEventListener('pageshow', tick)
    document.removeEventListener('visibilitychange', onVisible)
  })
  return { now, tick }
}
