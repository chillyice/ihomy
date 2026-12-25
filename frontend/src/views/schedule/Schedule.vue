<!-- 日程提醒页:近期条 + 月历 + 当日详情 + 待安排 + 日历/清单切换。
     清单筛选:近期=本月+下月;其余分类=该类全部记录(不按月截断)。
     地址栏兼容:?date=YYYY-MM-DD 选中该日;?tab=today 选中今天;?tab=plan 清单(近期);
     ?tab=anniversary 清单(纪念日);?tab=plan&focus=<planId> 清单定位高亮。 -->
<template>
  <div class="page">
    <Breadcrumb :items="[{ label: $t('schedule.title') }]" />

    <PageToolbar>
      <div class="tb-left">
        <el-radio-group v-model="view" size="small">
          <el-radio-button value="calendar">{{ $t('schedule.view.calendar') }}</el-radio-button>
          <el-radio-button value="list">{{ $t('schedule.view.list') }}</el-radio-button>
        </el-radio-group>
        <el-select v-if="view === 'list'" v-model="filter" size="small" class="filter-select" @change="onFilterChange">
          <el-option v-for="f in TYPE_FILTERS" :key="f" :label="filterLabel(f)" :value="f" />
        </el-select>
      </div>
      <div class="tb-right">
        <el-popover v-if="userStore.isLoggedIn" placement="bottom-end" trigger="click" :width="200">
          <template #reference>
            <el-button size="small" plain :aria-label="$t('schedule.sources')">
              <el-icon><Filter /></el-icon>
            </el-button>
          </template>
          <div class="source-panel">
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
        <el-button v-if="userStore.isLoggedIn" @click="openQuickRecord('record')">
          {{ $t('schedule.quickRecord.entry') }}
        </el-button>
        <el-button v-if="userStore.isLoggedIn" type="primary" @click="openCreate(selectedDate)">
          {{ $t('schedule.dialog.create') }}
        </el-button>
      </div>
    </PageToolbar>

    <div v-loading="loading">
      <ScheduleUpcoming v-if="view === 'calendar' && userStore.isLoggedIn" :items="visibleUpcoming" @pick="onPickUpcoming" />

      <!-- 宽屏双栏(≥900px 且屏幕短边 ≥600dp,判定唯一来源 useDevice.isWide):
           左月历、右当日 + 待安排,两列各自滚,页面不再被当日列表撑长。
           窄屏不加 `.wide-cols`,同一份 DOM 保持「月历 → 当日 → 待安排」的纵向顺序,
           不用 CSS order 重排(读屏顺序会错)。 -->
      <div v-if="view === 'calendar'" ref="wideEl" class="sched-wide" :class="{ 'wide-cols': viewWide }" :style="colStyle">
        <div class="wide-col sched-col-cal">
          <ScheduleCalendar
            v-model:selected="selectedDate"
            :grid="grid"
            :calendar-days="calendarDays"
            :events="visibleEventsDays"
            :year="cursor.year"
            :month="cursor.month"
            @change-month="changeMonth"
          />
        </div>
        <div class="wide-col sched-col-side">
          <ScheduleDayPanel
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
          <!-- 宽屏把「待安排」收进右列底部(当日面板之后);窄屏同一位置,顺序与旧版一致 -->
          <ScheduleUndated
            v-if="showUndated"
            :items="undated"
            @arrange="openPlanEditor"
            @edit="openPlanEditor"
            @delete="onDeleteUndated"
            @toggle="onToggleUndated"
            @open-plan="openUndatedPlan"
          />
        </div>
      </div>

      <template v-else>
        <ScheduleList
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

      <!-- 清单视图的待安排仍在清单之后(清单不是双栏) -->
      <ScheduleUndated
        v-if="view !== 'calendar' && showUndated"
        :items="undated"
        @arrange="openPlanEditor"
        @edit="openPlanEditor"
        @delete="onDeleteUndated"
        @toggle="onToggleUndated"
        @open-plan="openUndatedPlan"
      />
    </div>

    <ScheduleDialog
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
      v-model="quickVisible"
      :initial-tab="quickTab"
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
import { Filter } from '@element-plus/icons-vue'
import { anniversaryApi, memberApi, planApi, publicApi, reminderApi, scheduleApi, scheduleRecordApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { useDevice } from '@/composables/useDevice'
import { useWideCols } from '@/composables/useWideCols'
import { isNativeApp } from '@/utils/platform'
import { buildMonthGrid, isDateString, monthKey, monthRange, monthSpanRange, shiftMonth, todayString } from '@/utils/scheduleCalendar'
import { buildList, sortEvents } from '@/utils/scheduleList'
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
const { isWide: viewWide } = useDevice()

const today = todayString()
const view = ref('calendar')
const filter = ref('RECENT')
const selectedDate = ref(today)
const cursor = reactive({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) })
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
const loading = ref(false)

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

const grid = computed(() => buildMonthGrid(cursor.year, cursor.month))
// 来源开关只影响前端展示:后端仍返回全量,关掉某来源后当月圆点、当日列表、清单与近期条一起消失
const visibleEventsDays = computed(() => filterEventDays(eventsDays.value, sourcePrefs.value))
const visibleListDays = computed(() => filterEventDays(listDays.value, sourcePrefs.value))
const visibleUpcoming = computed(() => filterSourceItems(upcoming.value, sourcePrefs.value))
const dayItems = computed(() => sortEvents(visibleEventsDays.value[selectedDate.value] || []))
const dayInfo = computed(() => calendarDays.value[selectedDate.value] || null)
const listGroups = computed(() => buildList(visibleListDays.value, filter.value))
// 待安排只对登录用户有意义(游客拿到的是空数组,也从未请求过)
const showUndated = computed(() => userStore.isLoggedIn && undated.value.length > 0)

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

const filterLabel = (f) => t('schedule.filter.' + (f === 'RECENT' ? 'recent' : f))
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
const loadMonth = async () => {
  const key = monthKey(cursor.year, cursor.month)
  if (pendingKey === key) return
  pendingKey = key
  const seq = ++monthSeq
  loading.value = true
  try {
    const { from, to } = monthRange(cursor.year, cursor.month)
    const [cal, ev, dev] = await Promise.all([publicApi.calendar(key), scheduleApi.events(from, to), loadDeviceEvents(from, to)])
    if (seq !== monthSeq) return
    calendarDays.value = Object.fromEntries((cal?.days || []).map((d) => [d.date, d]))
    eventsDays.value = mergeDeviceEvents(ev?.days || {}, dev)
    undated.value = userStore.isLoggedIn && Array.isArray(ev?.undated) ? ev.undated : []
  } catch (e) {
    // 失败保留上一份数据,错误提示由 request 拦截器统一给出
  } finally {
    if (seq === monthSeq) {
      loading.value = false
      pendingKey = ''
    }
  }
}

// 清单数据:近期=本月+下月区间聚合(含系统日历);其他分类=该分类全部记录。
// 与月历各自独立缓存,切筛选/切视图时只重拉当前清单这一路。
let listSeq = 0
let pendingListKey = ''
const loadListData = async () => {
  const key = filter.value === 'RECENT' ? `RECENT:${today.slice(0, 7)}` : `CATEGORY:${filter.value}`
  if (pendingListKey === key) return
  pendingListKey = key
  const seq = ++listSeq
  loading.value = true
  try {
    let ev
    if (filter.value === 'RECENT') {
      const year = Number(today.slice(0, 4))
      const month = Number(today.slice(5, 7))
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
    // 失败保留上一份数据,错误提示由 request 拦截器统一给出
  } finally {
    if (seq === listSeq) {
      loading.value = false
      pendingListKey = ''
    }
  }
}

// 近期提醒单拉一份:勾完成后它要跟着掉下去,不必为刷新顶部条重拉五个列表
const loadUpcoming = async () => {
  if (!userStore.isLoggedIn) return
  upcoming.value = await scheduleApi.upcoming(7).catch(() => [])
}

// 家庭明细:纪念日对游客也公开(只读);其余四类登录后才请求,游客不发注定 401 的请求
const loadLists = async () => {
  const loggedIn = userStore.isLoggedIn
  const [anni, mem, pl, rem, up] = await Promise.all([
    anniversaryApi.list().catch(() => []),
    loggedIn ? memberApi.list().catch(() => []) : Promise.resolve([]),
    loggedIn ? planApi.list().catch(() => []) : Promise.resolve([]),
    loggedIn ? reminderApi.list().catch(() => []) : Promise.resolve([]),
    loggedIn ? scheduleApi.upcoming(7).catch(() => []) : Promise.resolve([]),
  ])
  anniversaries.value = Array.isArray(anni) ? anni : []
  members.value = Array.isArray(mem) ? mem : []
  plans.value = Array.isArray(pl) ? pl : []
  reminders.value = Array.isArray(rem) ? rem : []
  upcoming.value = Array.isArray(up) ? up : []
}

const reloadAll = async () => {
  await Promise.all([view.value === 'calendar' ? loadMonth() : loadListData(), loadLists()])
  if (view.value === 'list') await scrollToFocus()
}

// ---- 地址栏:旧链接兼容 + 当前状态回写 ----
const applyQuery = () => {
  const q = route.query
  const qd = typeof q.date === 'string' ? q.date : ''
  // 一次性「新建提醒」(快捷方式):弹一次就清参,刷新不再弹;q 里其它参数(tab/type/focus/date)保留
  if (q.new === '1') {
    if (isDateString(qd)) {
      selectedDate.value = qd
      cursor.year = Number(qd.slice(0, 4))
      cursor.month = Number(qd.slice(5, 7))
    }
    if (userStore.isLoggedIn) openCreate(isDateString(qd) ? qd : today, takeDraft('/plan'))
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
    selectedDate.value = today
    cursor.year = Number(today.slice(0, 4))
    cursor.month = Number(today.slice(5, 7))
    return
  }
  if (q.tab === 'anniversary') {
    view.value = 'list'
    filter.value = 'ANNIVERSARY'
    focusId.value = null
    return
  }
  if (q.tab === 'plan') {
    view.value = 'list'
    filter.value = normalizeFilter(typeof q.type === 'string' ? q.type : '')
    const nextFocus = q.focus != null ? String(q.focus) : null
    // 换了一条深链才重新允许抢定位;同一条深链被用户打断后保持不动
    if (nextFocus !== focusId.value) focusAborted = false
    focusId.value = nextFocus
    return
  }
  view.value = 'calendar'
  selectedDate.value = today
  cursor.year = Number(today.slice(0, 4))
  cursor.month = Number(today.slice(5, 7))
}

const syncQuery = () => {
  let query
  if (view.value === 'calendar') query = { date: selectedDate.value }
  else if (filter.value === 'ANNIVERSARY') query = { tab: 'anniversary' }
  else
    query = {
      tab: 'plan',
      ...(filter.value !== 'RECENT' ? { type: filter.value } : {}),
      ...(focusId.value ? { focus: focusId.value } : {}),
    }
  const same = ['date', 'tab', 'type', 'focus'].every((k) => String(route.query[k] ?? '') === String(query[k] ?? ''))
  if (!same) {
    if (route.query.kind && route.query.id) Object.assign(query, { kind: route.query.kind, id: route.query.id })
    router.replace({ path: '/plan', query })
  }
}

// ---- 交互 ----
const changeMonth = (delta) => {
  const next = shiftMonth(cursor.year, cursor.month, delta)
  cursor.year = next.year
  cursor.month = next.month
  // 选中日不在新月份里时落到 1 号,避免详情停在上个月的某天
  const sel = selectedDate.value
  if (Number(sel.slice(0, 4)) !== next.year || Number(sel.slice(5, 7)) !== next.month) {
    selectedDate.value = `${monthKey(next.year, next.month)}-01`
  }
}

const onPickUpcoming = (it) => {
  view.value = 'calendar'
  selectedDate.value = it.date
  cursor.year = Number(it.date.slice(0, 4))
  cursor.month = Number(it.date.slice(5, 7))
  nextTick(() => document.getElementById('schedule-day')?.scrollIntoView({ behavior: 'smooth', block: 'start' }))
}

const onFilterChange = () => {
  focusId.value = null
}

const openCreate = (date, title = '') => {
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
const openQuickRecord = (tab = 'record', itemKey = '', itemName = '') => {
  if (!userStore.isLoggedIn) return
  quickTab.value = tab
  quickItemKey.value = itemKey
  quickItemName.value = itemName
  quickVisible.value = true
}
let quickReloadTimer = null
const onQuickChanged = () => {
  clearTimeout(quickReloadTimer)
  quickReloadTimer = setTimeout(() => reloadAll().catch(() => {}), 250)
}

const openDetail = (it) => {
  // 记一笔记录个人私有:不在通用详情弹窗展开,直接打开记一笔面板的报表并筛到该事件
  if (it.kind === 'RECORD') return openQuickRecord('report', it.itemKey || '', it.title || '')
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
  await Promise.all([view.value === 'calendar' ? loadMonth() : loadListData(), loadUpcoming()])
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
    if (view.value === 'calendar') loadMonth()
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
// 切视图或换筛选时按当前视图重拉对应数据:月历拉当月,清单拉近期/分类全部
watch([view, filter], () => {
  if (view.value === 'calendar') loadMonth()
  else loadListData()
})
watch([view, filter, selectedDate, focusId], syncQuery)
watch(
  () => route.fullPath,
  () => {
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

onMounted(async () => {
  applyQuery()
  await reloadAll()
  listsReady = true
  consumeDetailLink()
  scrollToFocus()
  await nextTick()
  remeasure()
})

onBeforeUnmount(() => {
  stopFocusScroll()
  clearTimeout(quickReloadTimer)
})
</script>

<style scoped>
.filter-select {
  width: 132px;
}
/* 宽屏双栏(≥900px 且短边 ≥600):62/38 在 .page 的 1100px 内容宽内分,不改全局宽度。
   列内滚动、不把页面撑高的通用规则在 main.css 的 .wide-col 段;窄屏没有 .wide-cols 类,
   同一份 DOM 退回纵向堆叠,顺序与旧版一致。 */
.wide-cols {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 38%;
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
  height: 28px;
  margin-right: 0;
}
</style>
