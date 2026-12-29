<template>
  <div class="page almanac">
    <Breadcrumb :items="[{ label: $t('tools.title'), to: '/tools' }, { label: $t('tools.almanac.title') }]" />
    <PageToolbar>
      <div class="tb-left alm-nav">
        <el-button
          size="small"
          :icon="ArrowLeft"
          :disabled="date === MIN_DATE"
          :aria-label="$t('tools.almanac.prevDay')"
          @click="selectDate(shiftDate(date, -1))"
        />
        <el-date-picker
          :model-value="date"
          size="small"
          type="date"
          value-format="YYYY-MM-DD"
          :clearable="false"
          :editable="false"
          :disabled-date="disabledDate"
          :placeholder="$t('tools.almanac.datePlaceholder')"
          :aria-label="$t('tools.almanac.datePlaceholder')"
          style="width: 136px"
          @update:model-value="selectDate"
        />
        <el-button
          size="small"
          :icon="ArrowRight"
          :disabled="date === MAX_DATE"
          :aria-label="$t('tools.almanac.nextDay')"
          @click="selectDate(shiftDate(date, 1))"
        />
        <el-button size="small" :disabled="isToday" :aria-label="$t('tools.almanac.today')" @click="selectDate(today)">
          {{ $t('tools.almanac.todayShort') }}
        </el-button>
      </div>
      <div class="tb-right alm-privacy">
        <el-icon><CircleCheck /></el-icon>{{ $t('tools.almanac.privacy') }}
      </div>
    </PageToolbar>

    <article v-if="almanac" class="card paper-surface alm-sheet" :aria-label="$t('tools.almanac.title')">
      <section class="alm-day">
        <header class="alm-date" aria-live="polite" aria-atomic="true">
          <time :datetime="date" :aria-label="solar.date">{{ date.slice(-2) }}</time>
          <div class="alm-date-copy">
            <strong :aria-label="$t('tools.almanac.lunar') + almanac.lunar.fullText">{{ almanac.lunar.text }}</strong>
            <div class="alm-weekday">
              <span>{{ solar.weekday }}</span>
              <span>{{ $t('tools.almanac.lunarYear', { year: almanac.lunar.yearGanZhi, zodiac: almanac.lunar.zodiac }) }}</span>
            </div>
            <div v-if="almanac.term || almanac.festivals.length" class="alm-festival">
              <span v-if="almanac.term" :title="$t('tools.almanac.term')">{{ almanac.term }}</span>
              <span v-for="festival in almanac.festivals" :key="festival" :title="$t('tools.almanac.festival')">{{ festival }}</span>
            </div>
          </div>
          <CalendarSprig class="alm-sprig" />
        </header>

        <div class="alm-meta">
          <div class="alm-pillars">
            <span>{{ selectedHour ? $t('tools.almanac.ganzhi') : $t('tools.almanac.datePillars') }}</span>
            <strong
              >{{ almanac.pillars.text }}
              <template v-if="selectedHour">{{ $t('tools.almanac.hourPillar', { value: selectedHour.ganZhi }) }}</template></strong
            >
          </div>
          <div class="alm-terms">
            <span :title="$t('tools.almanac.chongsha')">
              {{ $t('tools.almanac.chongValue', almanac.chong) }} · {{ $t('tools.almanac.shaValue', { dir: almanac.sha }) }}
            </span>
            <span v-if="almanac.nextTerm">{{
              $t('tools.almanac.nextTerm', { name: almanac.nextTerm.name, date: almanac.nextTerm.date })
            }}</span>
          </div>
        </div>

        <div v-for="kind in ['yi', 'ji']" :key="kind" class="alm-fortune">
          <strong class="alm-seal" :class="{ 'is-avoid': kind === 'ji' }">
            {{ kind === 'yi' ? $t('tools.almanac.yi') : $t('tools.almanac.ji') }}
          </strong>
          <div class="alm-words">
            <span v-for="word in expanded[kind] ? almanac[kind] : almanac[kind].slice(0, WORD_LIMIT)" :key="word">{{ word }}</span>
            <button
              v-if="almanac[kind].length > WORD_LIMIT"
              type="button"
              class="alm-link"
              :aria-expanded="expanded[kind]"
              @click="expanded[kind] = !expanded[kind]"
            >
              {{ expanded[kind] ? $t('tools.almanac.collapse') : $t('tools.almanac.more', { count: almanac[kind].length - WORD_LIMIT }) }}
              <el-icon><ArrowUp v-if="expanded[kind]" /><ArrowDown v-else /></el-icon>
            </button>
          </div>
        </div>
        <p class="alm-note">{{ $t('tools.almanac.note') }}</p>
      </section>

      <section class="alm-hours" :aria-label="$t('tools.almanac.hours')">
        <div class="alm-hours-heading">
          <div class="section-label">{{ $t('tools.almanac.hours') }}</div>
          <button v-if="isToday" type="button" class="alm-link" @click="pickedHour = null">
            <el-icon><Clock /></el-icon>{{ $t('tools.almanac.currentHour', { hour: almanac.hours[currentIndex].label }) }}
          </button>
        </div>
        <div class="alm-hours-grid">
          <button
            v-for="(hour, index) in almanac.hours"
            :key="hour.branch"
            type="button"
            class="alm-hour"
            :aria-pressed="selectedIndex === index"
            :aria-current="isToday && currentIndex === index ? 'time' : undefined"
            :aria-label="[hour.label, hour.range, hour.lucky ? $t('tools.almanac.hourLucky') : $t('tools.almanac.hourUnlucky')].join(' ')"
            @click="pickedHour = index"
          >
            <strong>{{ hour.branch }}</strong>
            <small :class="{ 'is-avoid': !hour.lucky }">{{
              hour.lucky ? $t('tools.almanac.hourLucky') : $t('tools.almanac.hourUnlucky')
            }}</small>
          </button>
        </div>
        <div class="alm-time" aria-live="polite" aria-atomic="true">
          <template v-if="selectedHour">
            <strong>{{ selectedHour.label }} {{ selectedHour.range }}</strong>
            <span v-if="selectedIndex === 0">{{ $t('tools.almanac.crossMidnight') }}</span>
            <span class="alm-time-value">{{ selectedHour.ganZhi }} · {{ selectedHour.god }}</span>
          </template>
          <span v-else>{{ $t('tools.almanac.pickHour') }}</span>
        </div>

        <details class="alm-details">
          <summary>
            <strong>{{ $t('tools.almanac.details') }}</strong>
            <span>{{ $t('tools.almanac.detailSummary') }}</span>
            <el-icon><ArrowDown /></el-icon>
          </summary>
          <dl>
            <dt>{{ $t('tools.almanac.jianchu') }}</dt>
            <dd>{{ $t('tools.almanac.officer', { name: almanac.jianchu }) }}</dd>
            <dt>{{ $t('tools.almanac.dayGod') }}</dt>
            <dd>
              {{ almanac.dayGod.name }} · {{ almanac.dayGod.auspicious ? $t('tools.almanac.pathGood') : $t('tools.almanac.pathBad') }}
            </dd>
            <dt>{{ $t('tools.almanac.nayin') }}</dt>
            <dd>{{ almanac.nayin }}</dd>
            <dt>{{ $t('tools.almanac.pengzu') }}</dt>
            <dd>
              <span v-for="line in almanac.pengzu" :key="line">{{ line }}</span>
            </dd>
          </dl>
          <div class="alm-glossary">
            <p>{{ $t('tools.almanac.yearHelp') }}</p>
            <p>{{ $t('tools.almanac.officerHelp') }}</p>
            <p>{{ $t('tools.almanac.nayinHelp') }}</p>
          </div>
        </details>

        <div v-if="canOpenPlan" class="alm-actions">
          <el-button :icon="Calendar" @click="openDay(false)">{{ $t('tools.almanac.viewDay') }}</el-button>
          <el-button v-if="userStore.isLoggedIn" type="primary" :icon="Plus" @click="openDay(true)">{{
            $t('tools.almanac.planDay')
          }}</el-button>
        </div>
      </section>
    </article>
    <div v-else class="card" role="alert">{{ $t('tools.almanac.unavailable') }}</div>
  </div>
</template>

<script setup>
import { computed, onMounted, onScopeDispose, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, ArrowLeft, ArrowRight, ArrowUp, Calendar, CircleCheck, Clock, Plus } from '@element-plus/icons-vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import CalendarSprig from '@/views/schedule/CalendarSprig.vue'
import { useUserStore } from '@/stores/user'
import { isPathHiddenNow } from '@/composables/useFeatureGates'
import {
  almanacHourIndex,
  buildAlmanac,
  formatSolarDate,
  isAlmanacDate,
  MAX_DATE,
  MIN_DATE,
  shiftDate,
  todayDate,
} from '@/utils/tools/almanac'

const WORD_LIMIT = 5
const { locale } = useI18n()
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const canOpenPlan = computed(() => !isPathHiddenNow('/plan'))
const expanded = reactive({ yi: false, ji: false })
const pickedHour = ref(null)
const now = ref(new Date())
const today = computed(() => todayDate(now.value))
const date = computed(() => (isAlmanacDate(route.query.date) ? route.query.date : today.value))
const isToday = computed(() => date.value === today.value)
const currentIndex = computed(() => almanacHourIndex(now.value.getHours()))
const selectedIndex = computed(() => pickedHour.value ?? (isToday.value ? currentIndex.value : null))
const solar = computed(() => formatSolarDate(date.value, locale.value))
const almanac = computed(() => {
  try {
    return buildAlmanac(date.value)
  } catch (error) {
    // 某些 WebView 不提供 Intl 中国历法，保留选日工具栏，避免整页空白。
    if (error instanceof RangeError) return null
    throw error
  }
})
const selectedHour = computed(() => almanac.value?.hours[selectedIndex.value])

function selectDate(value) {
  if (isAlmanacDate(value)) router.replace({ path: '/tools/almanac', query: { ...route.query, date: value } })
}

function disabledDate(value) {
  return value.getFullYear() < 1900 || value.getFullYear() > 2100
}

function openDay(create) {
  const query = { date: date.value }
  if (create && userStore.isLoggedIn) query.new = '1'
  router.push({ path: '/plan', query })
}

watch(date, () => {
  pickedHour.value = null
  expanded.yi = false
  expanded.ji = false
})

// 停在今天时跟随本地午夜，查看其他日期时保持原页。时辰在整点及从后台恢复时更新。
watch(today, (next, previous) => {
  if (route.query.date === previous) selectDate(next)
})

let timer
function refreshClock() {
  clearTimeout(timer)
  const time = new Date()
  now.value = time
  const nextHour = new Date(time.getFullYear(), time.getMonth(), time.getDate(), time.getHours() + 1)
  timer = setTimeout(refreshClock, Math.min(nextHour - time, 60000))
}

onMounted(() => {
  refreshClock()
  document.addEventListener('visibilitychange', refreshClock)
  window.addEventListener('pageshow', refreshClock)
})
onScopeDispose(() => {
  clearTimeout(timer)
  document.removeEventListener('visibilitychange', refreshClock)
  window.removeEventListener('pageshow', refreshClock)
})
</script>

<style scoped>
.almanac {
  container: almanac / inline-size;
}
.tb-left.alm-nav {
  gap: 6px;
  max-width: 100%;
}
.alm-nav .el-button + .el-button,
.alm-actions .el-button + .el-button {
  margin-left: 0;
}
.alm-privacy {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-privacy .el-icon {
  color: var(--leaf-ink);
}
.alm-sheet {
  --gutter: clamp(16px, 2.3cqi, 26px);
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.07fr);
  gap: var(--gutter);
  padding: 0 var(--gutter);
  font-size: 14px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.alm-sheet .is-avoid {
  color: var(--color-accent);
}
.alm-day,
.alm-hours {
  min-width: 0;
}
.alm-date {
  display: flex;
  align-items: center;
  gap: 14px;
  min-height: 112px;
  padding: 14px 0;
  border-bottom: 1px solid var(--color-border);
}
.alm-date time {
  color: var(--leaf-ink);
  font-size: 62px;
  font-variant-numeric: tabular-nums;
  font-weight: 500;
  letter-spacing: -0.035em;
  line-height: 1;
  flex: none;
}
.alm-date-copy {
  min-width: 0;
}
.alm-date-copy strong {
  font-size: 20px;
  font-weight: 600;
  letter-spacing: 0.06em;
}
.alm-weekday,
.alm-festival {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 9px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.alm-festival {
  margin-top: 3px;
  color: var(--color-accent);
  font-weight: 600;
}
.alm-sprig {
  width: min(36%, 152px);
  height: 88px;
  margin: -4px 0 -4px auto;
  opacity: 0.84;
  pointer-events: none;
}
.alm-meta {
  display: grid;
  gap: 4px;
  padding-block: 14px;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.alm-pillars,
.alm-terms {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 14px;
  align-items: baseline;
}
.alm-pillars strong {
  color: var(--color-text);
  font-size: 14px;
  font-weight: 500;
  word-break: keep-all;
}
.alm-fortune {
  display: flex;
  align-items: flex-start;
  gap: 13px;
  border-top: 1px solid var(--color-border);
  padding-block: 14px;
}
.alm-seal {
  flex: none;
  min-width: 32px;
  padding-inline: 5px;
  border-radius: 7px;
  box-shadow: inset 0 0 0 1.5px currentColor;
  color: var(--leaf-ink);
  font-size: 17px;
  font-weight: 600;
  text-align: center;
  line-height: 32px;
}
.alm-words {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0 14px;
  line-height: 32px;
  font-size: 15px;
}
.alm-words > span {
  white-space: nowrap;
}
.alm-note {
  margin: 0;
  border-top: 1px solid var(--color-border);
  padding-block: 14px 18px;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.alm-hours {
  display: flex;
  flex-direction: column;
  border-left: 1px solid var(--color-border);
  padding: 18px 0 20px var(--gutter);
}
.alm-hours-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
  min-height: 32px;
  margin-bottom: 12px;
}
.alm-hours-heading .section-label {
  margin: 0;
}
.alm-link,
.alm-hour {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  border: none;
  border-radius: 6px;
  padding: 0;
  min-height: 32px;
  font: inherit;
  color: var(--leaf-ink);
  background: transparent;
  cursor: pointer;
}
.alm-link {
  font-size: 13px;
  font-weight: 500;
}
.alm-hours-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 6px;
}
.alm-hour {
  position: relative;
  flex-direction: column;
  gap: 3px;
  min-height: 64px;
  border-radius: 9px;
  color: var(--color-text);
  background: color-mix(in srgb, var(--leaf-accent) 6%, transparent);
}
.alm-hour strong {
  font-size: 17px;
  font-weight: 600;
}
.alm-hour small {
  color: var(--leaf-ink);
  font-size: 12px;
}
.alm-hour[aria-pressed='true'] {
  background: var(--leaf-wash);
  box-shadow: inset 0 0 0 1.5px var(--leaf-accent);
}
.alm-hour[aria-current='time']::after {
  content: '';
  position: absolute;
  top: 6px;
  right: 6px;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--leaf-accent);
}
.alm-time {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  align-items: center;
  margin-block: 12px 16px;
  padding: 11px 14px;
  border-radius: 9px;
  background: var(--leaf-wash);
  color: var(--leaf-ink);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.alm-time-value {
  margin-left: auto;
}
.alm-details {
  border-top: 1px solid var(--color-border);
}
.alm-details summary {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 0;
  cursor: pointer;
  list-style: none;
}
.alm-details summary::-webkit-details-marker {
  display: none;
}
.alm-details summary strong {
  flex: none;
  font-weight: 600;
}
.alm-details summary span {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.alm-details summary .el-icon {
  margin-left: auto;
  flex: none;
}
.alm-details[open] summary .el-icon {
  transform: rotate(180deg);
}
.alm-details dl {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: 8px 20px;
  margin: 0 0 12px;
}
.alm-details dt,
.alm-glossary {
  color: var(--color-text-secondary);
}
.alm-details dd {
  margin: 0;
  display: flex;
  flex-wrap: wrap;
  column-gap: 12px;
}
.alm-glossary {
  padding-top: 10px;
  border-top: 1px dashed var(--color-border);
  font-size: 13px;
  line-height: 1.75;
}
.alm-glossary p {
  margin: 0 0 8px;
}
.alm-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: flex-end;
  padding-top: 12px;
  margin-top: auto;
}
.alm-link:focus-visible,
.alm-hour:focus-visible,
.alm-details summary:focus-visible {
  outline: 2px solid var(--leaf-ink);
  outline-offset: 2px;
}
@media (hover: hover) {
  .alm-hour:hover {
    background: var(--leaf-wash);
  }
  .alm-link:hover {
    text-decoration: underline;
    text-underline-offset: 3px;
  }
  .alm-details summary:hover {
    color: var(--leaf-ink);
  }
}
@container almanac (max-width: 700px) {
  .alm-sheet {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
  .alm-hours {
    border-left: 0;
    border-top: 1px solid var(--color-border);
    padding: 14px 0 16px;
  }
  .alm-date {
    min-height: 88px;
    gap: 12px;
  }
  .alm-date time {
    font-size: 50px;
  }
  .alm-date-copy strong {
    font-size: 18px;
  }
  .alm-sprig {
    width: min(33%, 130px);
    height: 72px;
  }
  .alm-meta,
  .alm-fortune,
  .alm-note {
    padding-block: 11px;
  }
  .alm-actions {
    padding-top: 8px;
  }
}
@container almanac (max-width: 430px) {
  .alm-privacy {
    display: none;
  }
  .alm-sheet {
    --gutter: 12px;
  }
  .alm-words {
    column-gap: 12px;
    font-size: 14px;
  }
  .alm-hours-grid {
    gap: 4px;
  }
  .alm-hour {
    min-height: 56px;
  }
  .alm-hour small {
    font-size: 11px;
  }
  .alm-time {
    gap: 3px 8px;
    padding-inline: 10px;
  }
  .alm-details summary span {
    display: none;
  }
}
@container almanac (max-width: 315px) {
  .alm-sprig {
    width: 23%;
  }
  .alm-nav {
    flex-wrap: wrap;
  }
  .alm-actions .el-button {
    flex: 1 1 auto;
  }
}
</style>
