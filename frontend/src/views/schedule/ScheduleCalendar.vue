<!-- 日历皮肤与键盘导航保持一致，单周模式只渲染选中周。 -->
<template>
  <section class="cal card" :class="{ 'week-only': week }">
    <header class="cal-head paper-heading">
      <div class="cal-nav">
        <button
          type="button"
          class="cal-arrow"
          :aria-label="$t(week ? 'schedule.agenda.previousWeek' : 'schedule.prevMonth')"
          @click="step(-1)"
        >
          <el-icon><ArrowLeft /></el-icon>
        </button>
        <span class="cal-title">{{ $t('schedule.monthTitle', { year, month }) }}</span>
        <button type="button" class="cal-arrow" :aria-label="$t(week ? 'schedule.agenda.nextWeek' : 'schedule.nextMonth')" @click="step(1)">
          <el-icon><ArrowRight /></el-icon>
        </button>
      </div>
      <el-button size="small" plain @click="pickToday">{{ $t('schedule.today') }}</el-button>
    </header>

    <div class="cal-week">
      <span v-for="k in WEEKDAY_KEYS" :key="k">{{ $t('schedule.weekday.' + k) }}</span>
    </div>

    <div class="cal-grid" @keydown="moveListFocus($event, '.cal-cell', true)">
      <button
        v-for="cell in cells"
        :key="cell.date"
        type="button"
        class="cal-cell"
        :class="{ 'out-month': !cell.inMonth, selected: cell.selected, 'is-today': cell.isToday }"
        :aria-current="cell.isToday ? 'date' : undefined"
        :aria-label="
          [
            cell.date,
            cell.festival,
            cell.lunar,
            cell.busy && $t('schedule.agenda.busy'),
            cell.holiday && $t(cell.holiday.type === 'HOLIDAY' ? 'schedule.holidayRest' : 'schedule.holidayWork'),
          ]
            .filter(Boolean)
            .join(' ')
        "
        :tabindex="cell.date === tabDate ? 0 : -1"
        @focus="focused = cell.date"
        @blur="focused = ''"
        :aria-pressed="cell.selected"
        @click="$emit('update:selected', cell.date)"
      >
        <span class="cell-day">{{ cell.day }}</span>
        <span v-if="cell.festival || prefs.lunar" class="cell-lunar" :class="{ festival: cell.festival }">{{
          cell.festival || cell.lunar
        }}</span>
        <span v-if="cell.holiday" class="cell-holiday" :class="cell.holiday.type.toLowerCase()">{{
          cell.holiday.type === 'HOLIDAY' ? $t('schedule.holidayRest') : $t('schedule.holidayWork')
        }}</span>
        <span class="cell-dots" aria-hidden="true"><i v-if="cell.busy" class="dot schedule" /></span>
      </button>
    </div>
    <footer v-if="compact || $slots.default" class="cal-foot">
      <slot />
      <button v-if="compact" class="week-toggle" type="button" :aria-expanded="!week" @click="emit('toggle-week')">
        <el-icon><ArrowDown v-if="week" /><ArrowUp v-else /></el-icon>{{ $t(week ? 'schedule.agenda.expand' : 'schedule.agenda.collapse') }}
      </button>
    </footer>
  </section>
</template>

<script setup>
// 纯展示组件:网格由 utils/scheduleCalendar.buildMonthGrid 生成,数据由外壳并行拉取
import { computed, ref } from 'vue'
import { moveListFocus } from '@/utils/listNavigation'
import { ArrowLeft, ArrowRight, ArrowUp, ArrowDown } from '@element-plus/icons-vue'
import { hasAgenda, visibleDates, stepDate } from '@/utils/scheduleAgenda'
import { WEEKDAY_KEYS, todayString } from '@/utils/scheduleCalendar'

const props = defineProps({
  compact: Boolean,
  today: { type: String, required: true },
  prefs: { type: Object, required: true },
  /** 42 格 [{date, day, inMonth, weekday}] */
  grid: { type: Array, required: true },
  /** 日期 → /public/calendar 的单日信息 */
  calendarDays: { type: Object, default: () => ({}) },
  /** 日期 → /schedule/events 的事项数组 */
  events: { type: Object, default: () => ({}) },
  year: { type: Number, required: true },
  month: { type: Number, required: true },
  selected: { type: String, default: '' },
})
const emit = defineEmits(['update:selected', 'toggle-week'])

// 初一显示农历月名(闰月带「闰」前缀),其余显示 初二…三十
const lunarOf = (info) => {
  if (!info) return ''
  return info.lunarDay === 1 ? info.lunarMonthText : info.lunarText
}

const week = computed(() => props.compact && props.prefs.week)
const step = (delta) => emit('update:selected', stepDate(props.selected, delta, week.value))
const cells = computed(() => {
  return visibleDates(props.grid, props.selected, week.value).map((cell) => {
    const info = props.calendarDays[cell.date]
    return {
      ...cell,
      lunar: lunarOf(info),
      festival: info?.festivals?.[0] || info?.term || '',
      busy: hasAgenda(props.events[cell.date], props.prefs.dueDots),
      holiday: info?.holiday || null,
      selected: cell.date === props.selected,
      isToday: cell.date === props.today,
    }
  })
})

// Tab 只停一次，方向键按七列移动，Enter / 空格交给原生按钮选日。
const focused = ref('')
const tabDate = computed(() => {
  const preferred = focused.value || props.selected
  return cells.value.some((cell) => cell.date === preferred) ? preferred : cells.value.find((cell) => cell.inMonth)?.date
})

const pickToday = () => emit('update:selected', todayString())
</script>

<style scoped>
.cal {
  padding: 16px 18px;
}
.cal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.cal-nav {
  display: flex;
  align-items: center;
  gap: 8px;
}
.cal-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text);
  min-width: 110px;
  text-align: center;
}
.cal-arrow {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  transition: background 0.2s ease;
}
.cal-arrow:focus-visible,
.cal-cell:focus-visible {
  outline: 2px solid var(--leaf-ink);
  outline-offset: -2px;
}
.cal-arrow:hover {
  background: rgba(var(--color-brand-rgb), 0.12);
}
.cal-week {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 4px;
  margin-bottom: 6px;
  text-align: center;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.cal-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 4px;
}
.cal-cell {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1px;
  min-height: 62px;
  padding: 6px 2px 4px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  color: var(--color-text);
  cursor: pointer;
  transition:
    background 0.2s ease,
    border-color 0.2s ease;
}
.cal-cell:hover {
  background: rgba(var(--color-brand-rgb), 0.1);
}
.cal-cell.out-month {
  opacity: 0.4;
}
.cal-cell.is-today .cell-day {
  background: var(--leaf-ink);
  color: var(--color-card);
}
.cal-cell.selected {
  background: var(--leaf-wash);
  border-color: var(--leaf-accent);
}
.cell-day {
  font-size: 17px;
  min-width: 26px;
  line-height: 26px;
  padding-inline: 2px;
  border-radius: 20px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.cell-lunar {
  font-size: 12px;
  line-height: 16px;
  color: var(--color-text-secondary);
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.cell-holiday {
  position: absolute;
  top: 3px;
  right: 3px;
  font-size: 10px;
  line-height: 14px;
  padding: 0 3px;
  border-radius: 4px;
}
.cell-holiday.holiday {
  background: rgba(168, 72, 58, 0.14);
  color: var(--color-accent);
}
.cell-holiday.workday {
  background: rgba(31, 58, 95, 0.12);
  color: var(--color-text-secondary);
}
.cell-dots {
  display: flex;
  gap: 3px;
  height: 6px;
  align-items: center;
}
.dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  display: inline-block;
}
.dot.schedule {
  background: var(--leaf-ink);
}

@media (any-pointer: coarse), (max-width: 768px) {
  .cal-head {
    flex-wrap: wrap;
    gap: 6px;
  }
  .cal-nav {
    gap: 4px;
  }
  .cal-arrow,
  .cal-head :deep(.el-button) {
    min-height: 44px;
    min-width: 44px;
  }
}

.cell-lunar.festival {
  color: var(--color-accent);
  font-weight: 600;
}
.cal-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  border-top: 1px solid var(--color-border);
  padding-top: 6px;
  margin-top: 10px;
}
.week-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 0 6px;
  min-height: 44px;
  background: transparent;
  border: 0;
  border-radius: 8px;
  color: var(--leaf-ink);
  font: inherit;
  font-size: 13px;
  cursor: pointer;
  margin-left: auto;
}
.week-toggle:hover {
  background: var(--leaf-wash);
}
.cal {
  container-type: inline-size;
}
.cal:has(.cal-foot) {
  padding-bottom: 6px;
}
@container (max-width:440px) {
  .cal-head {
    gap: 4px;
    flex-wrap: wrap;
    margin-bottom: 6px;
  }
  .cal-nav {
    gap: clamp(4px, 2cqi, 9px);
  }
  .cal-week,
  .cal-grid {
    column-gap: 0;
  }
  .cal-cell {
    padding: 2px 0;
    min-height: 50px;
    gap: 0;
  }
  .cell-day {
    min-width: 22px;
    line-height: 22px;
    font-size: 15px;
  }
  .cell-holiday {
    right: 0;
    top: 0;
    font-size: 10px;
    padding: 0 1px;
  }
  .cal-cell:has(.cell-holiday) .cell-day {
    transform: translateX(-4px);
  }
  .cell-lunar {
    font-size: 11px;
  }
  .cal-title {
    min-width: 0;
    font-size: 15px;
  }
  .cal-foot {
    gap: 2px;
    margin-top: 6px;
    padding-top: 2px;
  }
  .week-toggle {
    padding: 0 2px;
    font-size: 12px;
  }
}
@media (max-width: 480px) {
  .cal {
    padding: 10px 6px 6px;
  }
}
</style>
