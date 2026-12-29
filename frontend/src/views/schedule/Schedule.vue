<template>
  <div class="page schedule-page">
    <Breadcrumb :items="[{ label: $t('schedule.title') }]" />

    <PageToolbar>
      <div class="tb-left agenda-tabs">
        <el-radio-group v-model="view" size="small">
          <el-radio-button value="calendar">{{ $t('schedule.view.calendar') }}</el-radio-button>
          <el-radio-button value="list">{{ $t('schedule.view.list') }}</el-radio-button>
        </el-radio-group>
      </div>
      <div class="tb-right agenda-actions">
        <el-popover v-if="userStore.isLoggedIn" placement="bottom-end" trigger="click" :width="200">
          <template #reference>
            <el-button size="small" plain :aria-label="$t('schedule.sources')">
              <el-icon><Filter /></el-icon>
            </el-button>
          </template>
          <div class="source-panel">
            <el-checkbox v-for="name in ['lunar', 'dueDots', 'counts']" :key="name" v-model="display[name]" class="source-item">{{
              $t('schedule.agenda.' + name)
            }}</el-checkbox>
            <div class="section-label">{{ $t('schedule.sources') }}</div>
            <el-checkbox
              v-for="s in SOURCE_OPTIONS"
              :key="s"
              class="source-item"
              :model-value="sourcePrefs[s]"
              @change="setSource(s, $event)"
            >
              {{ $t('schedule.source.' + s) }}
            </el-checkbox>
          </div>
        </el-popover>
        <el-button
          v-if="userStore.isLoggedIn"
          type="primary"
          :icon="Plus"
          :aria-label="$t('schedule.dialog.create')"
          @click="openCreate(view === 'calendar' ? selectedDate : today)"
        >
          <span class="add-label">{{ $t('schedule.dialog.create') }}</span>
        </el-button>
      </div>
    </PageToolbar>

    <div v-if="view === 'list'" class="list-filters">
      <el-select class="range-select" :model-value="scope" :aria-label="$t('schedule.agenda.range')" @change="setRange">
        <el-option v-for="r in ranges" :key="r" :value="r" :label="$t(r === 'waiting' ? 'schedule.undated' : 'schedule.agenda.' + r)" />
      </el-select>
      <el-select
        v-if="scope !== 'waiting'"
        v-model="filter"
        :aria-label="$t('schedule.agenda.type')"
        class="filter-select"
        @change="onFilterChange"
      >
        <el-option v-for="f in filters" :key="f" :label="filterLabel(f)" :value="f" />
      </el-select>
    </div>
    <div v-loading="loading">
      <div v-if="failed" role="alert" class="load-failed card">
        {{ $t('schedule.agenda.failed') }} <el-button text @click="reloadAll">{{ $t('common.retry') }}</el-button>
      </div>
      <div v-if="view === 'calendar'" ref="wideEl" class="sched-wide" :class="{ 'wide-cols': viewWide }" :style="colStyle">
        <div class="wide-col sched-col-cal">
          <ScheduleCalendar
            v-model:selected="selectedDate"
            :grid="grid"
            :calendar-days="calendarDays"
            :events="visibleEventsDays"
            :year="cursor.year"
            :month="cursor.month"
            :compact="isMobile"
            :prefs="display"
            :today="today"
            @toggle-week="display.week = !display.week"
          >
            <template v-if="userStore.isLoggedIn" #default>
              <ScheduleUpcoming
                :items="visibleUpcoming"
                :waiting="visibleUndated.length"
                :today="today"
                :clock="clock"
                @pick="onPickUpcoming"
                @browse="setRange('next')"
                @waiting="setRange('waiting')"
              />
            </template>
          </ScheduleCalendar>
        </div>
        <div class="wide-col sched-col-side">
          <ScheduleDayPanel
            v-if="!failed"
            :counts="display.counts"
            :today="today"
            @quick="openQuickRecord"
            @create="openCreate(selectedDate)"
            :date="selectedDate"
            :items="dayItems"
            :info="dayInfo"
            :record-of="recordOf"
            @open="openDetail"
            @edit="openEdit"
            @delete="onDelete"
            @toggle="onToggle"
            @toggle-task="onToggleTask"
          />
        </div>
      </div>

      <template v-else-if="!failed">
        <ScheduleList
          v-if="scope !== 'waiting'"
          :loading="loading"
          @pick="onPickUpcoming"
          :groups="listGroups"
          :focus="focusId"
          :record-of="recordOf"
          :can-edit="userStore.isLoggedIn"
          @open="openDetail"
          @edit="openEdit"
          @delete="onDelete"
          @toggle="onToggle"
          @toggle-task="onToggleTask"
        />
      </template>

      <div v-if="view === 'list' && scope === 'waiting' && !showUndated && !loading && !failed" class="empty-card card">
        {{ $t('schedule.agenda.noWaiting') }}
      </div>
      <ScheduleUndated
        v-if="view === 'list' && showUndated && !failed && (scope === 'waiting' || focusId)"
        :items="visibleUndated"
        @arrange="openPlanEditor"
        @edit="openPlanEditor"
        @delete="onDeleteUndated"
        @toggle="onToggleUndated"
        @open-plan="openUndatedPlan"
      />
    </div>

    <ScheduleDialog
      ref="editorPanel"
      :initial-draft="editorDraft"
      :initial-title="initialTitle"
      v-model="editorVisible"
      :item="editing"
      :default-date="defaultDate"
      :members="members"
      @saved="onSaved"
    />
    <ScheduleDetail
      v-model="detailVisible"
      :kind="detailKind"
      :record="detailRecord"
      @edit="onDetailEdit"
      @delete="onDelete"
      @saved="onSaved"
      @content-saved="reloadAll"
    />
    <QuickRecordDialog
      ref="quickPanel"
      :initial-draft="quickDraft"
      v-model="quickVisible"
      :initial-tab="quickTab"
      :initial-date="quickDate"
      :initial-record-id="quickRecordId"
      :initial-item-key="quickItemKey"
      :initial-item-name="quickItemName"
      @changed="onQuickChanged"
    />
  </div>
</template>

<script setup>
// 数据分三路:月历基础数据(公共)+ 区间聚合/清单分类数据(游客可读)+ 家庭明细(登录后,用于编辑与子任务)
// 切月只重拉月历基础数据与区间聚合;清单按「近期(本月+下月)」或分类全部单独取数,家庭明细与近期提醒只在挂载/保存后刷新
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Filter, Plus } from '@element-plus/icons-vue'
import { anniversaryApi, memberApi, planApi, publicApi, reminderApi, scheduleApi, scheduleRecordApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useLayoutState } from '@/composables/useLayoutState'
import { useDevice } from '@/composables/useDevice'
import { useWideCols } from '@/composables/useWideCols'
import { isNativeApp } from '@/utils/platform'
import { buildMonthGrid, isDateString, monthKey, monthRange, monthSpanRange, todayString } from '@/utils/scheduleCalendar'
import { buildList, sortEvents } from '@/utils/scheduleList'
import { loadDisplayPrefs, saveDisplayPrefs, upcomingDays } from '@/utils/scheduleAgenda'
import { TYPE_FILTERS } from '@/utils/scheduleType'
import {
  SOURCE_OPTIONS,
  filterEventDays,
  filterSourceItems,
  isReadOnlySource,
  loadSourcePrefs,
  saveSourcePrefs,
} from '@/utils/scheduleSource'
import Breadcrumb from '@/components/Breadcrumb.vue'
import PageToolbar from '@/components/PageToolbar.vue'
import ScheduleCalendar from './ScheduleCalendar.vue'
import ScheduleUpcoming from './ScheduleUpcoming.vue'
import ScheduleDayPanel from './ScheduleDayPanel.vue'
import ScheduleList from './ScheduleList.vue'
import ScheduleUndated from './ScheduleUndated.vue'
import { takeDraft } from '@/native/shortcutDraft'
import ScheduleDialog from './dialogs/ScheduleDialog.vue'
import ScheduleDetail from './dialogs/ScheduleDetail.vue'
import QuickRecordDialog from './dialogs/QuickRecordDialog.vue'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
// 宽屏判定只在这里取一次(页面/模板禁止自己读 window.innerWidth);
// 别名 viewWide:useGameView 里同名的是「游戏宽屏开关」,语义无关
const { isWide: viewWide, isMobile } = useDevice()

const today = ref(todayString())
const clock = ref('')
const display = reactive(loadDisplayPrefs())
watch(display, saveDisplayPrefs)
const scope = ref('span')
const ranges = computed(() => (userStore.isLoggedIn ? ['span', 'next', 'waiting', 'history'] : ['span', 'history']))
const filters = computed(() =>
  TYPE_FILTERS.filter((f) => {
    if (f === 'RECENT') return scope.value !== 'history'
    if (!userStore.isLoggedIn) return f === 'ANNIVERSARY'
    return scope.value !== 'next' || !['RECORD', 'PLAN'].includes(f)
  }),
)
const dataFailed = ref(false)
const quickDate = ref('')
const quickRecordId = ref(null)

const view = ref('calendar')
const filter = ref('RECENT')
const selectedDate = ref(today.value)
const cursor = reactive({ year: Number(today.value.slice(0, 4)), month: Number(today.value.slice(5, 7)) })
const focusId = ref(null)

const calendarDays = ref({})
const eventsDays = ref({})
const listDays = ref({})
const undated = ref([])
const upcoming = ref([])
const sourcePrefs = ref(loadSourcePrefs())
const anniversaries = ref([])
const plans = ref([])
const reminders = ref([])
const members = ref([])
const dataLoading = ref(false)
const upcomingFailed = ref(false)
const upcomingLoading = ref(false)
const showingUpcoming = computed(() => view.value === 'list' && scope.value === 'next')
const failed = computed(() => (showingUpcoming.value ? upcomingFailed.value : dataFailed.value))
const loading = computed(() => (showingUpcoming.value ? upcomingLoading.value : dataLoading.value))

const editorVisible = ref(false)
const initialTitle = ref('')
const editing = ref(null)
const defaultDate = ref('')
const detailVisible = ref(false)
const detailRef = ref(null)
// 记一笔面板:默认「记一笔」页;从日程里的记录行点进来时定位到报表页并预选该事件
const quickVisible = ref(false)
const quickTab = ref('record')
const quickItemKey = ref('')
const quickItemName = ref('')
const quickPanel = ref(null)
const quickDraft = ref(null)
const editorPanel = ref(null)
const editorDraft = ref(null)
// 使用与书架、聊天一致的路由级内存交接。只保存正在输入的值，不缓存家庭明细。
onBeforeUnmount(() => {
  quickDraft.value = quickVisible.value ? quickPanel.value?.readDraft?.() : null
  editorDraft.value = editorVisible.value && !editing.value ? editorPanel.value?.readDraft?.() : null
})
const resumed = useLayoutState(
  { quickDraft, quickDate, quickRecordId, quickTab, quickItemKey, quickItemName, editorDraft, defaultDate, selectedDate, scope, filter },
  { followQuery: true },
)
if (resumed && userStore.isLoggedIn) quickVisible.value = !!quickDraft.value

const grid = computed(() => buildMonthGrid(cursor.year, cursor.month))
// 来源开关只影响前端展示:后端仍返回全量,关掉某来源后当月圆点、当日列表、清单与近期条一起消失
const visibleEventsDays = computed(() => filterEventDays(eventsDays.value, sourcePrefs.value))
const visibleListDays = computed(() => filterEventDays(listDays.value, sourcePrefs.value))
const visibleUpcoming = computed(() => filterSourceItems(upcoming.value, sourcePrefs.value))
const dayItems = computed(() => sortEvents(visibleEventsDays.value[selectedDate.value] || []))
const dayInfo = computed(() => calendarDays.value[selectedDate.value] || null)
const listGroups = computed(() => {
  const days = scope.value === 'next' ? upcomingDays(visibleUpcoming.value) : visibleListDays.value
  // 私人记录只有在主动选择该类型时才展示名称。
  return buildList(days, filter.value)
    .map((g) => ({ ...g, items: g.items.filter((it) => it.kind !== 'RECORD' || (userStore.isLoggedIn && filter.value === 'RECORD')) }))
    .filter((g) => g.items.length)
})
const visibleUndated = computed(() => filterSourceItems(undated.value, sourcePrefs.value))
// 待安排只对登录用户有意义(游客拿到的是空数组,也从未请求过)
const showUndated = computed(() => userStore.isLoggedIn && visibleUndated.value.length > 0)

// ---- 宽屏双栏:列内滚动净高 ----
// 量法抽在 composables/useWideCols(相册 / 文件 / 图书馆共用同一份,这里只负责在
// 「进出宽屏、切视图、近期条/待安排出现」时重新量)。
const { wideEl, colStyle, remeasure } = useWideCols(viewWide)

const onViewportChange = () => remeasure()
const detailKind = computed(() => detailRef.value?.kind || 'PLAN')
const detailRecord = computed(() => {
  if (!detailRef.value) return null
  const kind = detailRef.value.kind
  const pool = kind === 'ANNIVERSARY' ? anniversaries.value : kind === 'REMINDER' ? reminders.value : plans.value
  return pool.find((x) => x.id === detailRef.value.id) || null
})

const filterLabel = (f) => (f === 'RECENT' ? t('schedule.agenda.all') : t('schedule.filter.' + f))
// 旧链接 ?type=ALL 映射为近期;未知值也回落近期
const normalizeFilter = (raw) => {
  if (raw === 'ALL') return 'RECENT'
  return TYPE_FILTERS.includes(raw) ? raw : 'RECENT'
}

// 事件 → 完整记录:纪念日看提前提醒,计划看子任务,提醒看重复与时刻
const recordOf = (it) => {
  if (it.kind === 'ANNIVERSARY') return anniversaries.value.find((a) => a.id === it.id) || null
  if (it.kind === 'REMINDER' || it.kind === 'TASK') return reminders.value.find((r) => r.id === it.id) || null
  if (it.kind === 'PLAN') return plans.value.find((p) => p.id === it.id) || null
  if (it.kind === 'PLAN_TASK') return plans.value.find((p) => p.id === it.planId) || null
  return null
}

// ---- 系统日历(仅原生壳,用户主动开启后才读) ----
// 只做展示:不进近期条、不可勾选/编辑,按「标题+日期+时间」与站内事项去重;
// 未开启/未授权/网页端一律返回 null,loadMonth 原样用服务端数据。
const dayStart = (s) => {
  const [y, m, d] = String(s).split('-').map(Number)
  return new Date(y, (m || 1) - 1, d || 1)
}
const dayEnd = (s) => {
  const d = dayStart(s)
  d.setDate(d.getDate() + 1)
  return d
}
const loadDeviceEvents = async (from, to) => {
  if (!userStore.isLoggedIn) return null
  try {
    const m = await import('@/native/calendarExport')
    return await m.readDeviceCalendar(dayStart(from), dayEnd(to))
  } catch (e) {
    return null
  }
}
const mergeDeviceEvents = (days, deviceItems) => {
  if (!deviceItems || !deviceItems.length) return days
  const seen = new Set()
  Object.values(days).forEach((list) =>
    (list || []).forEach((it) => seen.add(`${it.title}|${it.date}|${String(it.time || '').slice(0, 5)}`)),
  )
  const out = { ...days }
  for (const d of deviceItems) {
    const key = `${d.title}|${d.date}|${d.time || ''}`
    if (seen.has(key)) continue
    seen.add(key)
    if (!out[d.date]) out[d.date] = []
    out[d.date] = [
      ...out[d.date],
      {
        kind: 'DEVICE_CALENDAR',
        id: d.id,
        title: d.title,
        date: d.date,
        time: d.time || null,
        source: 'DEVICE_CALENDAR',
        readOnly: true,
      },
    ]
  }
  return out
}

// 月历数据:基础日历 + 当月区间聚合(含补格);切月只重拉这一路。
// pending 与 seq 只做两件事:同一月份的并发重复请求直接跳过、旧月份的慢响应丢弃,
// 否则快速连点翻月会被先发后到的响应覆盖成上个月。
let monthSeq = 0
let pendingKey = ''
const loadMonth = async (force = false) => {
  const key = monthKey(cursor.year, cursor.month)
  if (!force && pendingKey === key) return
  pendingKey = key
  dataFailed.value = false
  const seq = ++monthSeq
  dataLoading.value = true
  try {
    const { from, to } = monthRange(cursor.year, cursor.month)
    const [cal, ev, dev] = await Promise.all([publicApi.calendar(key), scheduleApi.events(from, to), loadDeviceEvents(from, to)])
    if (seq !== monthSeq) return
    calendarDays.value = Object.fromEntries((cal?.days || []).map((d) => [d.date, d]))
    eventsDays.value = mergeDeviceEvents(ev?.days || {}, dev)
    undated.value = userStore.isLoggedIn && Array.isArray(ev?.undated) ? ev.undated : []
  } catch (e) {
    if (seq === monthSeq) dataFailed.value = true
  } finally {
    if (seq === monthSeq) {
      dataLoading.value = false
      pendingKey = ''
    }
  }
}

// 分类历史使用单类接口，区间内切类型只过滤当前数据。
let listSeq = 0
let pendingListKey = ''
const loadListData = async (force = false) => {
  if (scope.value === 'next') return
  const key = scope.value === 'history' ? 'history:' + filter.value : scope.value + ':' + today.value.slice(0, 7)
  if (!force && pendingListKey === key) return
  pendingListKey = key
  dataFailed.value = false
  const seq = ++listSeq
  dataLoading.value = true
  try {
    let ev
    if (scope.value === 'waiting') {
      ev = await scheduleApi.events(today.value, today.value)
      if (seq !== listSeq) return
    } else if (scope.value === 'span') {
      const year = Number(today.value.slice(0, 4))
      const month = Number(today.value.slice(5, 7))
      const { from, to } = monthSpanRange(year, month, 2)
      const [res, dev] = await Promise.all([scheduleApi.events(from, to), loadDeviceEvents(from, to)])
      if (seq !== listSeq) return
      ev = { ...res, days: mergeDeviceEvents(res?.days || {}, dev) }
    } else {
      ev = await scheduleApi.categoryEvents(filter.value)
      if (seq !== listSeq) return
    }
    listDays.value = ev?.days || {}
    undated.value = userStore.isLoggedIn && Array.isArray(ev?.undated) ? ev.undated : []
  } catch (e) {
    if (seq === listSeq) dataFailed.value = true
  } finally {
    if (seq === listSeq) {
      dataLoading.value = false
      pendingListKey = ''
    }
  }
}

// 近期提醒单拉一份:勾完成后它要跟着掉下去,不必为刷新顶部条重拉五个列表
let upcomingSeq = 0
const loadUpcoming = async () => {
  if (!userStore.isLoggedIn) return
  const seq = ++upcomingSeq
  upcomingLoading.value = true
  upcomingFailed.value = false
  try {
    const data = await scheduleApi.upcoming(7)
    if (seq === upcomingSeq) upcoming.value = Array.isArray(data) ? data : []
  } catch {
    if (seq === upcomingSeq) {
      upcoming.value = []
      upcomingFailed.value = true
    }
  } finally {
    if (seq === upcomingSeq) upcomingLoading.value = false
  }
}

// 家庭明细:纪念日对游客也公开(只读);其余四类登录后才请求,游客不发注定 401 的请求
const loadLists = async () => {
  const loggedIn = userStore.isLoggedIn
  const [anni, mem, pl, rem] = await Promise.all([
    anniversaryApi.list().catch(() => []),
    loggedIn ? memberApi.list().catch(() => []) : Promise.resolve([]),
    loggedIn ? planApi.list().catch(() => []) : Promise.resolve([]),
    loggedIn ? reminderApi.list().catch(() => []) : Promise.resolve([]),
    loadUpcoming(),
  ])
  anniversaries.value = Array.isArray(anni) ? anni : []
  members.value = Array.isArray(mem) ? mem : []
  plans.value = Array.isArray(pl) ? pl : []
  reminders.value = Array.isArray(rem) ? rem : []
}

const reloadAll = async () => {
  await Promise.all([view.value === 'calendar' ? loadMonth(true) : loadListData(true), loadLists()])
  if (view.value === 'list') await scrollToFocus()
}

// ---- 地址栏:旧链接兼容 + 当前状态回写 ----
const applyQuery = () => {
  const q = route.query
  const qd = typeof q.date === 'string' ? q.date : ''
  // 一次性「新建提醒」(快捷方式):弹一次就清参,刷新不再弹;q 里其它参数(tab/type/focus/date)保留
  if (q.new === '1') {
    view.value = 'calendar'
    if (isDateString(qd)) {
      selectedDate.value = qd
      cursor.year = Number(qd.slice(0, 4))
      cursor.month = Number(qd.slice(5, 7))
    }
    if (userStore.isLoggedIn) openCreate(isDateString(qd) ? qd : today.value, takeDraft('/plan'))
    const rest = { ...q }
    delete rest.new
    router.replace({ path: '/plan', query: rest }).catch(() => {})
    return
  }
  if (isDateString(qd)) {
    view.value = 'calendar'
    selectedDate.value = qd
    cursor.year = Number(qd.slice(0, 4))
    cursor.month = Number(qd.slice(5, 7))
    return
  }
  if (q.tab === 'today') {
    view.value = 'calendar'
    selectedDate.value = today.value
    cursor.year = Number(today.value.slice(0, 4))
    cursor.month = Number(today.value.slice(5, 7))
    return
  }
  if (q.tab === 'anniversary') {
    scope.value = 'history'
    view.value = 'list'
    filter.value = 'ANNIVERSARY'
    focusId.value = null
    return
  }
  if (q.tab === 'plan') {
    view.value = 'list'
    filter.value = normalizeFilter(typeof q.type === 'string' ? q.type : '')
    // 没有 scope 的旧类型链接始终是该类的全部记录。
    scope.value = ranges.value.includes(q.scope) ? q.scope : filter.value === 'RECENT' ? 'span' : 'history'
    if (!filters.value.includes(filter.value)) filter.value = filters.value[0]
    const nextFocus = q.focus != null ? String(q.focus) : null
    // 换了一条深链才重新允许抢定位;同一条深链被用户打断后保持不动
    if (nextFocus !== focusId.value) focusAborted = false
    focusId.value = nextFocus
    return
  }
  view.value = 'calendar'
  selectedDate.value = today.value
  cursor.year = Number(today.value.slice(0, 4))
  cursor.month = Number(today.value.slice(5, 7))
}

const syncQuery = () => {
  if (route.path !== '/plan') return
  let query
  if (view.value === 'calendar') query = { date: selectedDate.value }
  else if (filter.value === 'ANNIVERSARY' && scope.value === 'history' && !focusId.value) query = { tab: 'anniversary' }
  else
    query = {
      tab: 'plan',
      scope: scope.value,
      ...(filter.value !== 'RECENT' ? { type: filter.value } : {}),
      ...(focusId.value ? { focus: focusId.value } : {}),
    }
  const same = ['date', 'tab', 'type', 'focus', 'scope'].every((k) => String(route.query[k] ?? '') === String(query[k] ?? ''))
  if (!same) {
    if (route.query.kind && route.query.id) Object.assign(query, { kind: route.query.kind, id: route.query.id })
    router.replace({ path: '/plan', query })
  }
}

// ---- 交互 ----
const setRange = (value) => {
  scope.value = value
  focusId.value = null
  if (value === 'waiting' || !filters.value.includes(filter.value)) filter.value = filters.value[0]
  view.value = 'list'
}

const onPickUpcoming = (it) => {
  view.value = 'calendar'
  selectedDate.value = it.date
  cursor.year = Number(it.date.slice(0, 4))
  cursor.month = Number(it.date.slice(5, 7))
  if (isMobile.value) nextTick(() => document.getElementById('schedule-day')?.scrollIntoView({ block: 'nearest' }))
}

const onFilterChange = () => {
  focusId.value = null
}

const openCreate = (date, title = '') => {
  editorDraft.value = null
  initialTitle.value = title
  editing.value = null
  defaultDate.value = date && isDateString(date) ? date : selectedDate.value
  editorVisible.value = true
}

// 亲友圈分享来的条目只读:详情页看,不弹编辑(写侧永远在所属家庭)
const openReadOnlyDetail = (it) => {
  detailRef.value = { kind: it.kind === 'TASK' ? 'REMINDER' : it.kind, id: it.id }
  detailVisible.value = true
}
// A family-home link resolves only against the records this member can actually see.
let listsReady = false
const consumeDetailLink = () => {
  const { kind, id } = route.query
  if (!listsReady || !['PLAN', 'REMINDER', 'ANNIVERSARY'].includes(kind) || !/^\d+$/.test(String(id))) return
  const event = { kind, id: Number(id) }
  if (recordOf(event)) openReadOnlyDetail(event)
  else ElMessage.warning(t('schedule.detail.noData'))
  const query = { ...route.query }
  delete query.kind
  delete query.id
  router.replace({ path: '/plan', query })
}

const openEdit = (it) => {
  const record = recordOf(it)
  if (!record) return ElMessage.warning(t('schedule.detail.noData'))
  if (record.readOnly) return openReadOnlyDetail(it)
  editing.value = { kind: it.kind, record }
  editorVisible.value = true
}

// 无日期计划:与编辑同一个弹窗,选日期即完成「安排日期」。
// 待安排列表来自聚合接口的精简项(没有说明/子任务),必须回查完整计划再填表,
// 否则保存会把说明清空;回查不到时宁可提示也不拿精简项硬填。
const openPlanEditor = (p) => {
  const record = plans.value.find((x) => x.id === p.id)
  if (!record) return ElMessage.warning(t('schedule.detail.noData'))
  editing.value = { kind: 'PLAN', record }
  editorVisible.value = true
}

// 记一笔面板入口:记录行点开直接进报表并筛到该事件;连续记/撤回后聚合刷新合并成一次
const openQuickRecord = (tab = 'record', itemKey = '', itemName = '', date = selectedDate.value, id = null) => {
  if (!userStore.isLoggedIn || !isDateString(date) || date > today.value) return
  quickDraft.value = null
  quickDate.value = date
  quickRecordId.value = id
  quickTab.value = tab
  quickItemKey.value = itemKey
  quickItemName.value = itemName
  quickVisible.value = true
}
let quickReloadTimer = null
const onQuickChanged = () => {
  clearTimeout(quickReloadTimer)
  quickReloadTimer = setTimeout(() => {
    if (view.value === 'calendar') loadMonth(true)
    else loadListData(true)
  }, 250)
}

const openDetail = (it) => {
  // 记一笔记录个人私有:不在通用详情弹窗展开,直接打开记一笔面板的报表并筛到该事件
  if (it.kind === 'RECORD') return openQuickRecord('report', it.itemKey || '', it.title || '', it.date, it.id)
  // 只读来源(贷款/理财/食材)不在日程页展开详情,直接跳原页面修改
  if (isReadOnlySource(it)) {
    if (it.link) router.push(it.link)
    return
  }
  // 分享来的提醒/每日任务:只读详情(不要落到编辑弹窗)
  if (it.readOnly) return openReadOnlyDetail(it)
  if (it.kind === 'REMINDER' || it.kind === 'TASK') return openEdit(it)
  if (it.kind === 'PLAN_TASK') detailRef.value = { kind: 'PLAN', id: it.planId }
  else detailRef.value = { kind: it.kind, id: it.id }
  detailVisible.value = true
}

// 来源开关:只存本机偏好,不发请求、不改后端返回
const setSource = (source, on) => {
  sourcePrefs.value = { ...sourcePrefs.value, [source]: !!on }
  saveSourcePrefs(sourcePrefs.value)
}

const onDetailEdit = ({ kind, record }) => {
  if (record?.readOnly) return
  detailVisible.value = false
  editing.value = { kind, record }
  editorVisible.value = true
}

const onToggle = async (it) => {
  // 亲友圈分享来的提醒:完成态跟所属家庭走,本家庭不勾(后端也会按别家口径落库)
  if (it.readOnly) return
  // 循环提醒按当日勾选;一次性提醒忽略日期
  await reminderApi.toggleDone(it.id, it.kind === 'TASK' ? it.date : undefined)
  await Promise.all([view.value === 'calendar' ? loadMonth(true) : loadListData(true), loadUpcoming()])
  // 原生壳内立即重排闹钟(勾完成的那期不再响);Web 端动态 import 直接跳过
  if (isNativeApp()) {
    import('@/native/reminders').then((m) => m.syncNotifications()).catch(() => {})
  }
}

const onToggleTask = async (it) => {
  await planApi.updateTask(it.id, { done: it.done ? 0 : 1 })
  await reloadAll()
}

// 删除有两条入口:日程行给的是 events 项({kind,id}),详情弹窗给的是 {kind,record},两种都要吃
const onDelete = async (payload) => {
  // 记一笔记录:没有完整记录池,直接用行上的 id/标题;本人独占接口(个人私有)
  if (payload.kind === 'RECORD') {
    const id = payload.id
    if (!id) return
    await ElMessageBox.confirm(t('schedule.dialog.deleteMessage', { title: payload.title || '' }), t('common.deleteConfirm'), {
      type: 'warning',
      closeOnClickModal: true,
    })
    await scheduleRecordApi.remove(id)
    ElMessage.success(t('common.deleted'))
    detailVisible.value = false
    await reloadAll()
    return
  }
  const record = payload.record || recordOf(payload)
  const id = record?.id ?? payload.id
  if (!id) return
  // 分享来的条目不能删(行内按钮已隐藏,这里再兜一层)
  if (record?.readOnly) return
  const title = payload.kind === 'ANNIVERSARY' ? record?.name : record?.title
  await ElMessageBox.confirm(t('schedule.dialog.deleteMessage', { title: title || '' }), t('common.deleteConfirm'), {
    type: 'warning',
    closeOnClickModal: true,
  })
  if (payload.kind === 'ANNIVERSARY') await anniversaryApi.remove(id)
  else if (payload.kind === 'REMINDER' || payload.kind === 'TASK') await reminderApi.remove(id)
  else if (payload.kind === 'PLAN') await planApi.remove(id)
  else return
  ElMessage.success(t('common.deleted'))
  detailVisible.value = false
  await reloadAll()
}

const onDeleteUndated = async (p) => {
  await ElMessageBox.confirm(t('schedule.dialog.deleteMessage', { title: p.title }), t('common.deleteConfirm'), {
    type: 'warning',
    closeOnClickModal: true,
  })
  if (p.kind === 'PLAN_TASK') await planApi.deleteTask(p.id)
  else await planApi.remove(p.id)
  ElMessage.success(t('common.deleted'))
  await reloadAll()
}

// 待安排里的无日期计划/子任务都直接勾完成;子任务完成后由后端同步父计划状态
const onToggleUndated = async (p) => {
  if (p.kind === 'PLAN_TASK') await planApi.updateTask(p.id, { done: p.done ? 0 : 1 })
  else await planApi.update(p.id, { status: p.done ? 'ACTIVE' : 'DONE' })
  await reloadAll()
}

const openUndatedPlan = (p) => {
  if (!p.planId) return
  detailRef.value = { kind: 'PLAN', id: p.planId }
  detailVisible.value = true
}

const onSaved = async (payload) => {
  // 新建了无日期计划或把计划改了日期时,待安排与月历都要跟着刷新
  detailVisible.value = false
  editorDraft.value = null
  await reloadAll()
  if (payload?.kind === 'ITEM' || payload?.kind === 'PLAN') focusId.value = null
}

// 清单数据分批到、外壳挂载后还会把内容区滚回顶部、路由切换期布局仍在变高变矮:
// 单次滚动(含 scrollIntoView)会被后到的重排覆盖,实测 2.5s 后还会被推离目标位置。
// 做法:4 秒窗口内每 250ms 按「内容坐标绝对值」校正一次(幂等,已就位就跳过),
// 布局稳定后自然停在同一位置;离开页面立即停表。
// 用户主动滚动(wheel / touchmove / 翻页键)视为「我不要你定位了」,立刻停表且本次深链不再抢。
let focusTimer = null
let focusAborted = false
let focusEvtTarget = null
const FOCUS_KEYS = new Set(['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End', ' '])

const onFocusInterrupt = (e) => {
  // 不用 scroll 事件判断:自己的校正也会触发 scroll,会立刻自我中断
  if (e.type === 'keydown' && !FOCUS_KEYS.has(e.key)) return
  focusAborted = true
  stopFocusScroll()
}

const unbindFocusInterrupt = () => {
  if (!focusEvtTarget) return
  focusEvtTarget.removeEventListener('wheel', onFocusInterrupt)
  focusEvtTarget.removeEventListener('touchmove', onFocusInterrupt)
  focusEvtTarget.removeEventListener('keydown', onFocusInterrupt)
  focusEvtTarget = null
}

const stopFocusScroll = () => {
  if (focusTimer) clearInterval(focusTimer)
  focusTimer = null
  unbindFocusInterrupt()
}

// 监听挂在实际滚动容器上(暖居 .gc-main / 光尘 window);容器第一 tick 之后才稳定,允许换绑
const bindFocusInterrupt = () => {
  if (!focusId.value) return
  const node = document.getElementById('schedule-row-PLAN-' + focusId.value)
  const box = node?.closest('.gc-main')
  const target = box && box.scrollHeight > box.clientHeight + 10 ? box : window
  if (target === focusEvtTarget) return
  unbindFocusInterrupt()
  focusEvtTarget = target
  target.addEventListener('wheel', onFocusInterrupt, { passive: true })
  target.addEventListener('touchmove', onFocusInterrupt, { passive: true })
  target.addEventListener('keydown', onFocusInterrupt)
}

const scrollToFocus = () => {
  // 本次深链已被用户打断:后续数据变化重新起表也不许抢
  if (focusAborted) return
  // 返回 true 表示已经就位(不需要再动),连续 3 次就位就停表
  const scroll = () => {
    if (!focusId.value || view.value !== 'list') return true
    const node = document.getElementById('schedule-row-PLAN-' + focusId.value)
    if (!node) return false
    const centered = (viewportHeight, nodeHeight) => (viewportHeight - nodeHeight) / 2
    // 以节点真正所在的滚动容器为准:暖居主题主区是 .gc-main,光尘走 window。
    // 挂载早期页面还可能不在外壳里,closest 为 null 时按 window 处理,后续 tick 再校正。
    const box = node.closest('.gc-main')
    if (box && box.scrollHeight > box.clientHeight + 10) {
      const nodeTop = node.getBoundingClientRect().top - box.getBoundingClientRect().top + box.scrollTop
      const max = box.scrollHeight - box.clientHeight
      const target = Math.max(0, Math.min(max, nodeTop - centered(box.clientHeight, node.offsetHeight)))
      if (Math.abs(box.scrollTop - target) > 4) {
        box.scrollTo({ top: target, behavior: 'instant' })
        return false
      }
      return true
    }
    const nodeTop = node.getBoundingClientRect().top + window.scrollY
    const target = Math.max(0, nodeTop - centered(window.innerHeight, node.offsetHeight))
    if (Math.abs(window.scrollY - target) > 4) {
      window.scrollTo({ top: target, behavior: 'instant' })
      return false
    }
    return true
  }
  let okStreak = 0
  let ticks = 0
  const tick = () => {
    bindFocusInterrupt()
    okStreak = scroll() ? okStreak + 1 : 0
    if (++ticks >= 24 || okStreak >= 3) stopFocusScroll()
  }
  stopFocusScroll()
  scroll()
  bindFocusInterrupt()
  focusTimer = setInterval(tick, 250)
}

watch(
  () => [cursor.year, cursor.month],
  () => {
    if (!initializing && view.value === 'calendar') loadMonth()
  },
)
// 选中日落到别的月份(点「今天」、点补格日期、点近期条)时跟着换月,
// 否则详情显示的日子不在当前网格里,看不到它在月历上的圆点
watch(selectedDate, (d) => {
  if (!isDateString(d)) return
  const y = Number(d.slice(0, 4))
  const m = Number(d.slice(5, 7))
  if (y !== cursor.year || m !== cursor.month) {
    cursor.year = y
    cursor.month = m
  }
})
let initializing = true
// 同一个时间范围下切换类型不重复取数。离开当前范围让旧的慢响应失效。
watch([view, scope, () => (scope.value === 'history' ? filter.value : '')], () => {
  if (initializing) return
  monthSeq++
  listSeq++
  pendingKey = ''
  pendingListKey = ''
  dataFailed.value = false
  dataLoading.value = false
  if (view.value === 'calendar') loadMonth()
  else {
    listDays.value = {}
    loadListData()
  }
})
watch([view, scope, filter, selectedDate, focusId], syncQuery)
watch(
  () => route.fullPath,
  () => {
    if (route.path !== '/plan') return
    applyQuery()
    consumeDetailLink()
  },
)
watch(
  [() => view.value, () => listGroups.value, () => focusId.value],
  () => {
    if (view.value === 'list') scrollToFocus()
  },
  { flush: 'post' },
)
// 双栏净高会随这几件事变:进出宽屏、切回月历视图、近期条/待安排出现把顶边下推
watch([viewWide, () => view.value], onViewportChange)
watch([() => showUndated.value, () => visibleUpcoming.value.length, () => loading.value], onViewportChange)

let timer
const refreshClock = () => {
  const now = new Date()
  clock.value = String(now.getHours()).padStart(2, '0') + ':' + String(now.getMinutes()).padStart(2, '0')
  const date = todayString(now)
  if (today.value !== date) {
    if (selectedDate.value === today.value) selectedDate.value = date
    today.value = date
    reloadAll()
  }
}
onMounted(async () => {
  refreshClock()
  timer = setInterval(refreshClock, 30000)
  document.addEventListener('visibilitychange', refreshClock)
  applyQuery()
  if (resumed && userStore.isLoggedIn && editorDraft.value) editorVisible.value = true
  await nextTick()
  initializing = false
  await reloadAll()
  listsReady = true
  consumeDetailLink()
  scrollToFocus()
  await nextTick()
  remeasure()
})

onBeforeUnmount(() => {
  clearInterval(timer)
  document.removeEventListener('visibilitychange', refreshClock)
  stopFocusScroll()
  clearTimeout(quickReloadTimer)
})
</script>

<style scoped>
.list-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}
.agenda-tabs :deep(.el-radio-button__inner) {
  font-size: 14px;
  min-width: 60px;
  padding-block: 9px;
}
.range-select {
  width: 205px;
}
.filter-select {
  width: 152px;
}
.load-failed,
.empty-card {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 12px;
  padding: 20px;
}
.sched-wide {
  container-type: inline-size;
}
.wide-cols {
  display: grid;
  grid-template-columns: minmax(0, 1.4fr) minmax(300px, 1fr);
  gap: 16px;
}
.sched-col-cal,
.sched-col-side {
  min-width: 0;
}
/* 右列顶部与左列齐平:单栏时当日面板靠 12px 上边距与前一块分开,双栏里不需要 */
.wide-cols .sched-col-side :deep(.day) {
  margin-top: 0;
}
.source-panel {
  display: flex;
  flex-direction: column;
}
.source-panel .section-label {
  margin: 0 0 4px;
}
.source-item {
  min-height: 34px;
  margin-right: 0;
}

@media (any-pointer: coarse), (max-width: 768px) {
  .source-item,
  .agenda-actions :deep(.el-button),
  .agenda-tabs :deep(.el-radio-button__inner),
  .list-filters :deep(.el-select__wrapper) {
    min-height: 44px;
    min-width: 44px;
  }
  .agenda-tabs :deep(.el-radio-button__inner) {
    display: inline-flex;
    align-items: center;
    justify-content: center;
  }
}
@media (max-width: 540px) {
  .sched-wide {
    padding-bottom: 60px;
  }
  .add-label {
    display: none;
  }
  .agenda-actions :deep(.el-button) {
    margin: 0;
    padding: 0 10px;
  }
  .agenda-actions :deep(.el-button .el-icon + span) {
    margin-left: 0;
  }
  .range-select,
  .filter-select {
    flex: 1;
    min-width: 114px;
  }
}
</style>
