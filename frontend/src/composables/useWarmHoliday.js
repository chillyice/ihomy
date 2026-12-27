import { computed, onScopeDispose, shallowRef, watch } from 'vue'
import { publicApi, scheduleApi } from '@/api'
import { activityRevision } from '@/api/activity'
import { todayStr } from '@/utils/date'
import { useDayTick } from './useDayTick'

export const WARM_HOLIDAY_KEY = Symbol('warm-holiday')

// 沿用 CalendarService 的节日名及同日顺序。休假、补班标记不代表当天过节。
export const festivals = {
  春节: 'spring',
  元宵节: 'lantern',
  龙抬头: 'dragon',
  中和节: 'harmony',
  花朝节: 'flowers',
  上巳节: 'outing',
  寒食节: 'coldFood',
  端午节: 'boat',
  七夕: 'qixi',
  中元节: 'ghost',
  中秋节: 'moon',
  重阳节: 'doubleNinth',
  下元节: 'lowerYuan',
  腊八节: 'laba',
  小年: 'littleYear',
  除夕: 'reunion',
  元旦: 'newYear',
  情人节: 'valentine',
  妇女节: 'women',
  植树节: 'trees',
  愚人节: 'april',
  劳动节: 'labor',
  青年节: 'youth',
  儿童节: 'children',
  建党节: 'july',
  建军节: 'army',
  教师节: 'teachers',
  国庆节: 'national',
  平安夜: 'eve',
  圣诞节: 'christmas',
  母亲节: 'mother',
  父亲节: 'father',
  感恩节: 'thanks',
  清明: 'qingming',
  冬至: 'solstice',
}

export function publicHoliday(day) {
  for (const name of day?.festivals || []) {
    if (Object.hasOwn(festivals, name)) return festivals[name]
  }
  return Object.hasOwn(festivals, day?.term) ? festivals[day.term] : null
}

// 首页把关联成员的纪念日统一标为 birthday，先看明确的名称。忌日等不挂庆祝装饰。
function occasion(event) {
  const name = event.label ?? event.title ?? ''
  if (/忌日|祭日|忌辰|冥诞|逝世|去世|悼念|离世|追思|公祭|亡故|memorial|death|passing/i.test(name)) return null
  if (/结婚|婚礼|婚纪念|领证|成婚|银婚|金婚|婚庆|wedding|marriage/i.test(name)) return 'wedding'
  if (/毕业|graduation|commencement/i.test(name)) return 'graduation'
  if (/生日|生辰|周岁|寿辰|大寿|birthday/i.test(name)) return 'birthday'
  if (/恋爱|相识|相恋|订婚|定情|在一起|engagement/i.test(name)) return 'love'
  if (/乔迁|搬家|入宅|新居|入住|housewarming|move.in/i.test(name)) return 'home'
  if (/纪念|周年|anniversary/i.test(name)) return 'anniversary'
  if (event.type === 'birthday' || event.members?.length) return 'birthday'
  return null
}

const priority = ['wedding', 'birthday', 'graduation', 'love', 'home', 'anniversary']

export function familyHoliday(events, date) {
  const kinds = new Set()
  for (const event of events || []) {
    if (event.date !== date || event.readOnly || event.sharedFrom || event.shared) continue
    kinds.add(occasion(event))
  }
  return priority.find((kind) => kinds.has(kind)) ?? null
}

export function ownEvents(app, user, query) {
  const id = user.userInfo?.familyId
  if (!user.isLoggedIn || !id || query.hid || query.home_id || !app.familyLoaded || String(id) !== String(app.family?.id)) return null
  return app.stats.upcomingEvents
}

const background = { isBackgroundRead: () => true }

// 默认直接用首页摘要。跨日、写入纪念日或当天占满摘要三席时，查完整的纪念日分类。
// 只保留主题名，换家庭、离开暖居或过零点后不采纳旧响应。
function useOccasion(active, date, family) {
  const firstDay = date.value
  const initialRevision = activityRevision.anniversaries
  const events = computed(() => (active.value ? family?.value : null))
  const full = shallowRef()
  watch(
    [events, date, () => activityRevision.anniversaries],
    async ([rows, day, revision], _, onCleanup) => {
      full.value = undefined
      if (!rows) return
      const changed = revision !== initialRevision
      const capped = rows.length >= 3 && rows.every((row) => row.date === day)
      if (!changed && day === firstDay && !capped) return
      let stale = false
      onCleanup(() => {
        stale = true
      })
      const data = await scheduleApi.categoryEvents('ANNIVERSARY', background).catch(() => null)
      if (!stale && data?.days) full.value = familyHoliday(data.days[day], day)
    },
    { immediate: true, flush: 'sync' },
  )
  return computed(() => {
    if (!events.value) return null
    return full.value === undefined ? familyHoliday(events.value, date.value) : full.value
  })
}

// 当地日期独立于光影测试的模拟时间。同月复用一次月历，离线仍保留圣诞节原有的即时切换。
export function useWarmHoliday(active, family) {
  const { now } = useDayTick()
  const date = computed(() => todayStr(now.value))
  const personal = useOccasion(active, date, family)
  const calendar = shallowRef()
  const reconnect = shallowRef(0)
  const retry = () => reconnect.value++
  window.addEventListener('online', retry)
  onScopeDispose(() => window.removeEventListener('online', retry))
  watch(
    [() => active.value && date.value, reconnect],
    async ([day], _, onCleanup) => {
      if (!day) return
      const month = day.slice(0, 7)
      if (calendar.value?.month === month) return
      let stale = false
      onCleanup(() => {
        stale = true
      })
      const data = await publicApi.calendar(month, background).catch(() => null)
      if (!stale && data?.month === month) calendar.value = data
    },
    { immediate: true },
  )
  return computed(() => {
    if (!active.value) return null
    if (personal.value) return personal.value
    if (date.value.endsWith('-12-25')) return 'christmas'
    return publicHoliday(calendar.value?.days?.find((day) => day.date === date.value))
  })
}
