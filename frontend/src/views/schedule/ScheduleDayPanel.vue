<!-- 日期信息不占用日程行。个人记录只露出汇总，名称在本人主动打开后显示。 -->
<template>
  <section id="schedule-day" class="day card">
    <header class="day-head">
      <strong class="day-number" aria-hidden="true">{{ date.slice(-2) }}</strong>
      <div class="day-meta">
        <time class="day-date" :datetime="date" :aria-label="titleText">
          {{ monthAndWeekday }}<span v-if="date === today">{{ $t('schedule.upcomingToday') }}</span>
        </time>
        <RouterLink v-if="showAlmanac" class="lunar-link" :to="{ path: '/tools/almanac', query: { date } }">
          <span v-if="lunarText">{{ lunarText }} · </span>{{ $t('tools.almanac.title') }} <el-icon><ArrowRight /></el-icon>
        </RouterLink>
        <span v-else class="day-lunar">{{ lunarText }}</span>
        <div v-if="calendarRows.length" class="special-days">
          <span v-for="row in calendarRows" :key="row.key"
            >{{ row.title }}{{ row.cls === 'holiday' || row.cls === 'workday' ? ' · ' + row.label : '' }}</span
          >
        </div>
      </div>
      <CalendarSprig class="day-art" />
    </header>
    <div v-if="!isLoggedIn" class="guest-box">
      <span>{{ $t('schedule.guestLogin') }}</span>
      <el-button size="small" type="primary" plain @click="goLogin">{{ $t('schedule.loginAction') }}</el-button>
    </div>
    <div class="day-agenda">
      <template v-for="group in sections" :key="group.id">
        <button
          v-if="group.label"
          class="fold"
          type="button"
          :aria-expanded="opened[group.id] === true"
          @click="opened[group.id] = !opened[group.id]"
        >
          <el-icon><component :is="group.icon" /></el-icon>
          <span>{{ group.label }} · {{ group.rows.length }}</span>
          <span v-if="group.id === 'due' && !opened.due" class="due-name">{{ group.rows[0].title }}</span>
          <el-icon class="fold-arrow"><ArrowUp v-if="opened[group.id]" /><ArrowDown v-else /></el-icon>
        </button>
        <div v-if="!group.label || opened[group.id]" class="row-list">
          <ScheduleRow
            v-for="it in group.rows"
            :key="it.kind + '-' + it.id"
            :item="it"
            :record="recordOf(it)"
            :can-edit="isLoggedIn"
            in-day
            @open="$emit('open', $event)"
            @toggle="$emit('toggle', $event)"
            @toggle-task="$emit('toggle-task', $event)"
            @edit="$emit('edit', $event)"
            @delete="$emit('delete', $event)"
          />
        </div>
      </template>
      <div v-if="isLoggedIn && !sections.length" class="empty-hint">
        <span>{{ $t('schedule.dayEmpty') }}</span>
        <el-button text :icon="Plus" @click="$emit('create')">{{ $t('schedule.dialog.create') }}</el-button>
      </div>
    </div>
    <div v-if="isLoggedIn && date <= today" class="day-record">
      <button
        type="button"
        class="record-summary"
        :aria-label="$t('schedule.agenda.logs') + ' · ' + $t('schedule.agenda.private')"
        @click="$emit('quick', 'report')"
      >
        <el-icon><Lock /></el-icon><span>{{ $t('schedule.agenda.logs') }}</span>
        <span v-if="counts && groups.records.length" class="times">{{ $t('schedule.agenda.times', { n: groups.records.length }) }}</span>
        <el-icon><ArrowRight /></el-icon>
      </button>
      <button type="button" class="log-action" @click="$emit('quick', 'record')">
        <el-icon><EditPen /></el-icon>{{ $t(date === today ? 'schedule.quickRecord.entry' : 'schedule.agenda.backdate') }}
      </button>
    </div>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { ArrowRight, ArrowDown, ArrowUp, Bell, CircleCheck, Present, Lock, EditPen, Plus } from '@element-plus/icons-vue'
import { groupAgenda } from '@/utils/scheduleAgenda'
import CalendarSprig from './CalendarSprig.vue'
import { isPathHiddenNow } from '@/composables/useFeatureGates'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { useUserStore } from '@/stores/user'
import { weekdayKey } from '@/utils/scheduleCalendar'
import ScheduleRow from './ScheduleRow.vue'

const props = defineProps({
  today: { type: String, required: true },
  counts: Boolean,
  date: { type: String, required: true },
  /** 当日事项(已排序) */
  items: { type: Array, default: () => [] },
  /** /public/calendar 的单日信息,补格日期为空 */
  info: { type: Object, default: null },
  recordOf: { type: Function, required: true },
})
defineEmits(['quick', 'create', 'open', 'edit', 'delete', 'toggle', 'toggle-task'])

const { t, locale } = useI18n()
const router = useRouter()
const showAlmanac = computed(() => props.date >= '1900-01-01' && props.date <= '2100-12-31' && !isPathHiddenNow('/tools/almanac'))
const userStore = useUserStore()
const isLoggedIn = computed(() => userStore.isLoggedIn)

const groups = computed(() => groupAgenda(props.items))
const opened = ref({})
watch(
  () => props.date,
  () => {
    opened.value = {}
  },
)
const sections = computed(() => {
  const { anniversaries, schedule, due, done } = groups.value
  return [
    { id: 'ann', rows: anniversaries.slice(0, 1) },
    { id: 'moreAnn', label: t('schedule.agenda.moreAnn'), icon: Present, rows: anniversaries.slice(1) },
    { id: 'agenda', rows: schedule },
    { id: 'due', label: t('schedule.agenda.due'), icon: Bell, rows: due },
    { id: 'done', label: t('schedule.done'), icon: CircleCheck, rows: done },
  ].filter((group) => group.rows.length)
})

const titleText = computed(() => {
  const [, month, day] = props.date.split('-').map(Number)
  const weekday = t('schedule.weekdayLong.' + weekdayKey(props.date))
  return t('schedule.dayTitle', { month, day, weekday })
})

const monthAndWeekday = computed(() =>
  t('schedule.agenda.monthWeekday', {
    month: new Intl.DateTimeFormat(locale.value, { month: 'long', timeZone: 'UTC' }).format(new Date(props.date)),
    weekday: t('schedule.weekdayLong.' + weekdayKey(props.date)),
  }),
)
const lunarText = computed(() => {
  const lunar = [props.info?.lunarMonthText, props.info?.lunarText].filter(Boolean).join('')
  return lunar ? t('schedule.lunarPrefix') + lunar : ''
})

// 节日、节气与休班同名时只显示一次，同时保留休班语义。
const calendarRows = computed(() => {
  const info = props.info
  if (!info) return []
  const rows = []
  const seen = new Set()
  const push = (key, label, title, cls) => {
    const name = title || ''
    if (!name || seen.has(name)) return
    seen.add(name)
    rows.push({ key, label, title: name, cls })
  }
  const h = info.holiday
  if (h) {
    const rest = h.type === 'HOLIDAY'
    push(
      'holiday',
      t(rest ? 'schedule.holidayRest' : 'schedule.holidayWork'),
      h.name || t(rest ? 'schedule.dayKind.holiday' : 'schedule.dayKind.workday'),
      rest ? 'holiday' : 'workday',
    )
  }
  ;(info.festivals || []).forEach((name, i) => push('festival-' + i, t('schedule.dayKind.festival'), name, 'festival'))
  push('term', t('schedule.dayKind.term'), info.term, 'festival')
  return rows
})

const goLogin = () => router.push('/login')
</script>

<style scoped>
.day {
  display: flex;
  flex-direction: column;
  container-type: inline-size;
  padding: 0 18px 10px;
  scroll-margin-top: 88px;
  margin-top: 12px;
}
.day-head {
  display: flex;
  position: relative;
  align-items: center;
  gap: 14px;
  padding: 17px 0 12px;
  border-bottom: 1px solid var(--color-border);
}
.day-number {
  font-variant-numeric: tabular-nums;
  font-weight: 550;
  font-size: clamp(38px, 13cqi, 56px);
  letter-spacing: -0.04em;
  line-height: 1;
  color: var(--leaf-ink);
}
.day-meta {
  min-width: 0;
  flex: 1;
}
.day-date {
  font-size: 16px;
  font-weight: 600;
  line-height: 1.55;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.day-date span {
  color: var(--leaf-ink);
  font-size: 12px;
}
.day-art {
  width: 26%;
  align-self: flex-start;
  max-width: 145px;
  margin: -10px -17px 0 0;
  pointer-events: none;
}
.lunar-link {
  display: inline-flex;
  align-items: center;
  color: var(--leaf-ink);
  column-gap: 4px;
  flex-wrap: wrap;
  font-size: 13px;
  text-decoration: none;
  min-height: 32px;
}
.lunar-link:hover {
  text-decoration: underline;
}
.special-days {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  font-size: 13px;
  color: var(--color-accent);
}
.guest-box,
.empty-hint {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 6px;
  padding: 22px 0;
  color: var(--color-text-secondary);
  font-size: 14px;
}
.day-agenda {
  flex: 1;
  padding-block: 10px;
}
.row-list {
  display: grid;
  min-width: 0;
  gap: 4px;
  grid-template-columns: minmax(0, 1fr);
}
.fold,
.record-summary,
.log-action {
  display: flex;
  align-items: center;
  gap: 7px;
  min-height: 44px;
  font: inherit;
  font-size: 14px;
  border: 0;
  padding: 0 3px;
  background: none;
  color: var(--color-text);
  cursor: pointer;
}
.fold {
  width: 100%;
  border-top: 1px solid var(--color-border);
  text-align: left;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.fold-arrow {
  margin-left: auto;
}
.due-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
  flex: 1;
  color: var(--color-text);
}
.day-record {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  justify-content: space-between;
  border-top: 1px solid var(--color-border);
  padding-top: 10px;
}
.record-summary {
  flex-wrap: wrap;
  gap: 5px;
}
.times {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.log-action {
  font-weight: 600;
  color: var(--leaf-ink);
  background: var(--leaf-wash);
  border-radius: 10px;
  padding: 0 12px;
}
.fold:hover,
.record-summary:hover,
.log-action:hover {
  color: var(--color-brand-hover);
}
@media (any-pointer: coarse), (max-width: 768px) {
  .lunar-link,
  .guest-box :deep(.el-button),
  .empty-hint :deep(.el-button) {
    min-height: 44px;
  }
}
@media (max-width: 480px) {
  /* 预留移动端聊天浮钮的停靠位置。 */
  .day-record {
    justify-content: flex-start;
    gap: clamp(8px, 5cqi, 18px);
    padding-right: 36px;
  }
  .day {
    padding-inline: 12px;
  }
  .day-art {
    margin-right: -12px;
  }
  .day-head {
    gap: 9px;
    padding-block: 12px 6px;
  }
}
@container (max-width:335px) {
  .day-art {
    width: 18%;
  }
  .day-date {
    font-size: 15px;
  }
  .day-number {
    font-size: 36px;
  }
  .log-action {
    padding-inline: 8px;
  }
  .log-action,
  .record-summary {
    font-size: 13px;
  }
}
@media (prefers-contrast: more) {
  .day-art {
    display: none;
  }
}
</style>
