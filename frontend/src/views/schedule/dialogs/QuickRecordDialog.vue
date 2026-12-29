<!-- 今天直接记录，指定时间和历史日期需先选事件再确认。两个页签共用同一天和同一套明细操作。 -->
<template>
  <el-dialog
    v-model="visible"
    append-to-body
    class="dialog-lg quick-record-dialog"
    top="7vh"
    :title="heading"
    @opened="locateRecord"
    @closed="onClosed"
  >
    <template #header="{ titleId, titleClass }">
      <div class="qr-header">
        <span :id="titleId" :class="titleClass">{{ heading }}</span>
        <span class="qr-private"
          ><el-icon><Lock /></el-icon>{{ $t('schedule.quickRecord.private') }}</span
        >
      </div>
    </template>
    <div class="qr-panel">
      <div class="qr-top">
        <div class="qr-tabs">
          <button type="button" class="qr-tab" :aria-pressed="tab === 'record'" @click="switchTab('record')">
            {{ $t('schedule.quickRecord.tabRecord') }}
          </button>
          <button type="button" class="qr-tab" :aria-pressed="tab === 'report'" @click="switchTab('report')">
            {{ $t('schedule.quickRecord.tabReport') }}
          </button>
        </div>
        <time :datetime="day" class="qr-date">{{ prettyDay }}</time>
      </div>

      <template v-if="tab === 'record' && managing">
        <form class="qr-add-row" @submit.prevent="onAdd">
          <el-input
            v-model="newName"
            :maxlength="MAX_NAME_LENGTH"
            :placeholder="$t('schedule.quickRecord.addPlaceholder')"
            :aria-label="$t('schedule.quickRecord.addPlaceholder')"
          />
          <el-button type="primary" native-type="submit" :disabled="items.length >= MAX_ITEMS || !newName.trim()">
            {{ $t('schedule.quickRecord.add') }}
          </el-button>
        </form>
        <div class="qr-sub-head">
          <span class="qr-hint">{{ $t('schedule.quickRecord.orderHint', { n: FAVORITE_COUNT }) }}</span>
          <el-button text type="primary" @click="managing = false">{{ $t('schedule.quickRecord.done') }}</el-button>
        </div>
        <div v-for="(item, index) in items" :key="item.key" class="qr-manage-row">
          <span class="qr-rank" :class="{ favorite: index < FAVORITE_COUNT }">{{ index + 1 }}</span>
          <template v-if="editingKey === item.key">
            <el-input
              v-model="editingName"
              :maxlength="MAX_NAME_LENGTH"
              :aria-label="$t('common.edit')"
              @keyup.enter="confirmRename(item)"
              @keyup.esc.stop="cancelRename"
            />
            <button type="button" class="qr-action" :aria-label="$t('common.save')" @click="confirmRename(item)">
              <el-icon><Check /></el-icon>
            </button>
            <button type="button" class="qr-action" :aria-label="$t('common.cancel')" @click="cancelRename">
              <el-icon><Close /></el-icon>
            </button>
          </template>
          <template v-else>
            <span class="qr-name">{{ item.name }}</span>
            <span class="qr-actions">
              <button
                v-for="op in orderActions"
                :key="op.action"
                type="button"
                class="qr-action"
                :aria-label="actionLabel(op.action, item.name)"
                :title="$t(op.action)"
                :disabled="op.offset === 1 ? index === items.length - 1 : !index"
                @click="move(item, op.offset === 0 ? 0 : index + op.offset)"
              >
                <el-icon><component :is="op.icon" /></el-icon>
              </button>
              <button
                type="button"
                class="qr-action"
                :aria-label="actionLabel('common.edit', item.name)"
                :title="$t('common.edit')"
                @click="startRename(item)"
              >
                <el-icon><Edit /></el-icon>
              </button>
              <button
                type="button"
                class="qr-action danger"
                :aria-label="actionLabel('common.delete', item.name)"
                :title="$t('common.delete')"
                @click="onRemove(item)"
              >
                <el-icon><Delete /></el-icon>
              </button>
            </span>
          </template>
        </div>
        <p class="qr-hint">{{ $t('schedule.quickRecord.manageHint', { max: MAX_ITEMS }) }}</p>
      </template>

      <template v-else>
        <div v-if="tab === 'record'" class="qr-record">
          <div class="qr-sub-head">
            <strong>{{ $t(manual ? 'schedule.quickRecord.manualHint' : 'schedule.quickRecord.logNow') }}</strong>
            <button v-if="day === today" type="button" class="qr-link" @click="toggleManual">
              <el-icon><Clock /></el-icon>
              {{ $t(manual ? 'schedule.quickRecord.manualCancel' : 'schedule.quickRecord.manual') }}
            </button>
          </div>
          <div class="qr-chips">
            <button
              v-for="item in displayedItems"
              :key="item.key"
              type="button"
              class="qr-chip"
              :class="{ pending: pendingKeys[item.key], selected: manual && chosenKey === item.key }"
              :aria-pressed="manual ? chosenKey === item.key : undefined"
              :disabled="pendingKeys[item.key] || day > today || (manual && writingManual)"
              @click="onTap(item)"
            >
              <el-icon class="qr-icon"><component :is="itemIcons[item.key] || CollectionTag" /></el-icon>
              <span class="qr-chip-name">{{ item.name }}</span>
              <span class="qr-chip-count">{{
                failed || loading ? '–' : $t('schedule.quickRecord.times', { n: counts[item.key] || 0 })
              }}</span>
              <span class="qr-previous">{{
                failed || loading
                  ? '–'
                  : latest[item.key]
                    ? $t('schedule.quickRecord.previous', { time: timeOf(latest[item.key]) })
                    : $t('schedule.quickRecord.notYet')
              }}</span>
            </button>
          </div>
          <div v-if="!items.length" class="qr-empty">{{ $t('schedule.quickRecord.noItems') }}</div>
          <div class="qr-preset-tools">
            <button v-if="items.length > FAVORITE_COUNT" type="button" class="qr-link" :aria-expanded="expanded" @click="toggleExpanded">
              {{ expanded ? $t('schedule.quickRecord.collapse') : $t('schedule.quickRecord.allPresets', { n: items.length }) }}
              <el-icon><ArrowUp v-if="expanded" /><ArrowDown v-else /></el-icon>
            </button>
            <button type="button" class="qr-link manage" @click="startManage">
              <el-icon><Setting /></el-icon>{{ $t('schedule.quickRecord.manage') }}
            </button>
          </div>
          <form v-if="manual && items.length" class="qr-manual" @submit.prevent="submitManual">
            <span class="qr-choice">{{
              chosenItem ? $t('schedule.quickRecord.select', { name: chosenItem.name }) : $t('schedule.quickRecord.manualHint')
            }}</span>
            <label>
              <span>{{ $t('schedule.quickRecord.manualTime') }}</span>
              <input v-model="manualTime" class="qr-time" required type="time" :disabled="writingManual" />
            </label>
            <el-button type="primary" native-type="submit" :loading="writingManual" :disabled="!chosenItem || !manualTime || day > today">
              {{ $t('schedule.quickRecord.manualSubmit') }}
            </el-button>
          </form>
        </div>

        <div v-else class="qr-report">
          <div class="qr-filter-row">
            <button
              v-for="option in ranges"
              :key="option.value"
              class="qr-range"
              type="button"
              :aria-pressed="range === option.value"
              @click="pickRange(option.value)"
            >
              {{ $t(option.label) }}
            </button>
          </div>
          <div class="qr-filter-row">
            <el-select
              v-model="selectedItemKey"
              class="qr-filter"
              :empty-values="[null, undefined]"
              :placeholder="$t('schedule.quickRecord.allItems')"
              :aria-label="$t('schedule.quickRecord.eventFilter')"
              @change="onFilter"
            >
              <el-option value="" :label="$t('schedule.quickRecord.allItems')" />
              <el-option v-for="it in filterItems" :key="it.itemKey" :label="it.itemName" :value="it.itemKey" />
            </el-select>
            <span class="qr-hint">{{ period.from }} – {{ period.to }}</span>
          </div>
          <template v-if="report">
            <div class="qr-kpis">
              <div class="qr-kpi">
                <strong>{{ report.total }}</strong
                ><span>{{ $t('schedule.quickRecord.kpiTotal') }}</span>
              </div>
              <div class="qr-kpi">
                <strong>{{ report.activeDays }}</strong
                ><span>{{ $t('schedule.quickRecord.kpiActiveDays') }}</span>
              </div>
              <div class="qr-kpi">
                <strong class="qr-recent">{{ lastTime || '—' }}</strong
                ><span>{{ $t('schedule.quickRecord.kpiLast') }}</span>
              </div>
            </div>
            <div class="qr-sub-head">
              <strong>{{ $t('schedule.quickRecord.trend') }}</strong>
              <span class="qr-hint" aria-live="polite">{{ readout ? $t('schedule.quickRecord.barCount', readout) : '' }}</span>
            </div>
            <div ref="chartEl" class="qr-chart-scroll">
              <div class="qr-chart-cols">
                <button
                  v-for="bar in bars"
                  :key="bar.key"
                  class="qr-chart-col"
                  type="button"
                  :aria-pressed="focusedDay === bar.date"
                  :aria-label="$t('schedule.quickRecord.barLabel', { date: bar.date, n: bar.count })"
                  @mouseenter="previewDay = bar.date"
                  @mouseleave="previewDay = ''"
                  @focus="previewDay = bar.date"
                  @blur="previewDay = ''"
                  @click="pickDay(bar.date)"
                >
                  <span class="qr-chart-count">{{ bar.count }}</span>
                  <span class="qr-chart-bar-wrap"><span class="qr-chart-bar" :style="{ height: bar.height }"></span></span>
                  <span class="qr-chart-label">{{ bar.label }}</span>
                </button>
              </div>
            </div>
          </template>
        </div>

        <div v-if="failed" class="qr-empty" role="alert">
          {{ $t('schedule.quickRecord.failed') }}
          <button type="button" class="qr-link" @click="load">{{ $t('schedule.quickRecord.retry') }}</button>
        </div>
        <div v-else-if="loading && !groups.length" v-loading="true" class="qr-loading"></div>
        <div v-else ref="detailsEl" class="qr-detail">
          <div class="qr-sub-head">
            <strong>{{ detailTitle }}</strong>
            <button v-if="tab === 'report' && focusedDay" type="button" class="qr-link" @click="pickDay('')">
              {{ $t('schedule.quickRecord.showAllDays') }}
            </button>
            <span v-else-if="tab === 'record'" class="qr-hint">{{ $t('schedule.quickRecord.times', { n: dayRecords.length }) }}</span>
          </div>
          <div v-if="missing" class="qr-hint" role="status">{{ $t('schedule.quickRecord.focusMissing') }}</div>
          <div v-for="g in groups" :key="g.date" class="qr-day-group">
            <div v-if="tab === 'report' && !focusedDay" class="qr-day-head">{{ g.date }}</div>
            <div
              v-for="r in g.items"
              :key="r.id"
              class="qr-detail-row"
              :class="{ targeted: matchesFocus(r), 'qr-today-row': tab === 'record' }"
            >
              <template v-if="editingId === r.id">
                <form class="qr-revise" @submit.prevent="saveTime(r)">
                  <strong class="qr-name">{{ r.itemName }}</strong>
                  <input
                    v-model="editingTime"
                    class="qr-time"
                    :aria-label="$t('schedule.quickRecord.editTime')"
                    required
                    type="datetime-local"
                    min="1000-01-01T00:00"
                    :disabled="savingTime"
                  />
                  <div class="qr-actions">
                    <el-button size="small" type="primary" native-type="submit" :loading="savingTime">{{ $t('common.save') }}</el-button>
                    <el-button size="small" :disabled="savingTime" @click="cancelEditTime">{{ $t('common.cancel') }}</el-button>
                  </div>
                </form>
              </template>
              <template v-else>
                <time class="qr-detail-time">{{ timeOf(r.recordedAt) }}</time>
                <span class="qr-name">{{ r.itemName }}</span>
                <div class="qr-actions">
                  <button
                    type="button"
                    class="qr-action"
                    :aria-label="actionLabel('schedule.quickRecord.editTime', r.itemName)"
                    :title="$t('schedule.quickRecord.editTime')"
                    @click="startEditTime(r)"
                  >
                    <el-icon><Edit /></el-icon>
                  </button>
                  <button
                    type="button"
                    class="qr-action danger"
                    :aria-label="actionLabel('common.delete', r.itemName)"
                    :title="$t('common.delete')"
                    @click="deleteRecord(r)"
                  >
                    <el-icon><Delete /></el-icon>
                  </button>
                </div>
              </template>
            </div>
          </div>
          <div v-if="!groups.length && !missing" class="qr-empty">{{ $t(emptyKey) }}</div>
        </div>
      </template>
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, h, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  ArrowDown,
  ArrowUp,
  Check,
  Clock,
  Close,
  CollectionTag,
  Delete,
  Edit,
  Lock,
  Moon,
  Mug,
  Pouring,
  Setting,
  ToiletPaper,
  Top,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from '@/utils/overlayFeedback'
import { scheduleRecordApi } from '@/api'
import { bindHorizontalWheel } from '@/utils/horizontalWheel'
import {
  MAX_ITEMS,
  MAX_NAME_LENGTH,
  FAVORITE_COUNT,
  addItem,
  countByItem,
  filterReport,
  groupByDay,
  lastByItem,
  loadItems,
  localDay,
  moveItem,
  openRecordState,
  rangeOf,
  recordTime,
  removeItem,
  renameItem,
  saveItems,
  splitRecordedAt,
  timeOf,
  trendBars,
  ymd,
} from '@/utils/quickRecord'
import { ulid } from '@/utils/tools/generatorTool'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  initialTab: { type: String, default: 'record' },
  initialItemKey: { type: String, default: '' },
  initialItemName: { type: String, default: '' },
  initialDate: { type: String, default: '' },
  initialDraft: { type: Object, default: null },
  initialRecordId: { type: [String, Number], default: null },
})
const emit = defineEmits(['update:modelValue', 'changed'])
const { t, locale } = useI18n()
const visible = computed({ get: () => props.modelValue, set: (v) => emit('update:modelValue', v) })
const tab = ref('record')
const today = ref(ymd(new Date()))
const day = ref(today.value)
const manual = ref(false)
const manualTime = ref('')
const chosenKey = ref('')
const writingManual = ref(false)
const items = ref([])
const expanded = ref(false)
const managing = ref(false)
const newName = ref('')
const editingKey = ref('')
const editingName = ref('')
const editingId = ref(null)
const editingTime = ref('')
const savingTime = ref(false)
const pendingKeys = reactive(Object.create(null))
const lockTimers = new Map()
const dayRecords = ref([])
const loading = ref(false)
const failed = ref(false)
const range = ref('7')
const selectedItemKey = ref('')
const baseReport = ref(null)
const focusedDay = ref('')
const focusedId = ref(null)
const previewDay = ref('')
const chartEl = ref(null)
const detailsEl = ref(null)
let unbindWheel = null
let session = 0
let requestSeq = 0
let midnight = null
const itemIcons = Object.assign(Object.create(null), {
  'default-water': Mug,
  'default-period': Moon,
  'default-poop': ToiletPaper,
  'default-shower': Pouring,
})
const orderActions = [
  { action: 'schedule.quickRecord.pin', offset: 0, icon: Top },
  { action: 'schedule.quickRecord.up', offset: -1, icon: ArrowUp },
  { action: 'schedule.quickRecord.down', offset: 1, icon: ArrowDown },
]
const actionLabel = (key, name) => t('schedule.quickRecord.itemAction', { action: t(key), name })
const heading = computed(() =>
  t(day.value < today.value && tab.value === 'record' ? 'schedule.quickRecord.manualTitle' : 'schedule.quickRecord.title'),
)
const prettyDay = computed(
  () =>
    localDay(day.value)?.toLocaleDateString(locale.value, { year: 'numeric', month: 'short', day: 'numeric', weekday: 'short' }) ||
    day.value,
)
const displayedItems = computed(() => (expanded.value ? items.value : items.value.slice(0, FAVORITE_COUNT)))
const chosenItem = computed(() => items.value.find((item) => item.key === chosenKey.value))
const counts = computed(() => countByItem(dayRecords.value))
const latest = computed(() => lastByItem(dayRecords.value))
const ranges = computed(() => {
  const current = day.value === today.value
  return [
    { value: 'day', label: 'schedule.quickRecord.rangeDay' },
    { value: '7', label: current ? 'schedule.quickRecord.range7' : 'schedule.quickRecord.anchor7' },
    { value: '30', label: current ? 'schedule.quickRecord.range30' : 'schedule.quickRecord.anchor30' },
    { value: 'month', label: current ? 'schedule.quickRecord.rangeMonth' : 'schedule.quickRecord.anchorMonth' },
  ]
})
const period = computed(() => rangeOf(range.value, localDay(day.value)))
const report = computed(() => filterReport(baseReport.value, selectedItemKey.value))
const bars = computed(() => trendBars(report.value?.days || []))
const readout = computed(() => {
  const bar = bars.value.find((b) => b.date === (previewDay.value || focusedDay.value))
  return bar ? { date: bar.date, n: bar.count } : null
})
const filterItems = computed(() => {
  const list = [...(baseReport.value?.items || [])]
  const key = selectedItemKey.value
  if (key && !list.some((it) => it.itemKey === key)) {
    const name = items.value.find((it) => it.key === key)?.name || (key === props.initialItemKey && props.initialItemName) || key
    list.push({ itemKey: key, itemName: name })
  }
  return list
})
const lastTime = computed(() => {
  const at = report.value?.lastRecordedAt
  return at ? at.slice(5, 16) : ''
})
const groups = computed(() => {
  if (tab.value === 'record') return groupByDay(dayRecords.value)
  const all = groupByDay(report.value?.records || [])
  return focusedDay.value ? all.filter((g) => g.date === focusedDay.value) : all
})
const detailTitle = computed(() =>
  tab.value === 'report'
    ? focusedDay.value || t('schedule.quickRecord.details')
    : t(day.value === today.value ? 'schedule.quickRecord.todayRecords' : 'schedule.quickRecord.dayRecords'),
)
const emptyKey = computed(() => {
  if (tab.value === 'record' && day.value === today.value) return 'schedule.quickRecord.todayEmpty'
  return tab.value === 'report' && !focusedDay.value ? 'schedule.quickRecord.reportEmpty' : 'schedule.quickRecord.dayEmpty'
})
const matchesFocus = (r) => tab.value === 'report' && focusedId.value != null && String(r.id) === String(focusedId.value)
const missing = computed(() => tab.value === 'report' && focusedId.value != null && !groups.value.some((g) => g.items.some(matchesFocus)))

const ERR_KEY = {
  empty: 'nameEmpty',
  tooLong: 'nameTooLong',
  duplicate: 'nameDuplicate',
  full: 'itemsFull',
  missing: 'nameEmpty',
}
const showErr = (code) => ElMessage.warning(t('schedule.quickRecord.' + (ERR_KEY[code] || 'nameEmpty')))

const locateRecord = async () => {
  await nextTick()
  if (!visible.value || tab.value !== 'report') return
  const chart = chartEl.value
  if (chart) chart.scrollLeft = chart.scrollWidth
  if (focusedId.value != null) detailsEl.value?.querySelector('.targeted')?.scrollIntoView({ block: 'nearest' })
}
watch(
  chartEl,
  (el) => {
    unbindWheel?.()
    unbindWheel = el ? bindHorizontalWheel(el) : null
  },
  { flush: 'post' },
)

// 只加载当前页签。旧请求不能覆盖后切换的日期、区间或刚刚提交的内容。
const load = async () => {
  const seq = ++requestSeq
  loading.value = true
  failed.value = false
  try {
    if (tab.value === 'record') {
      const records = await scheduleRecordApi.list({ from: day.value, to: day.value })
      if (seq === requestSeq) dayRecords.value = records || []
    } else {
      const data = await scheduleRecordApi.report(period.value)
      if (seq !== requestSeq) return
      baseReport.value = data
      locateRecord()
    }
  } catch {
    if (seq === requestSeq) failed.value = true
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

const changed = () => {
  emit('changed')
  if (visible.value) load()
}

// 午夜后保留用户正查看的那一天，切为补记模式，避免点一次写到另一天。
const checkDay = () => {
  clearTimeout(midnight)
  if (!visible.value) return
  const now = new Date()
  today.value = ymd(now)
  if (day.value !== today.value) manual.value = true
  midnight = setTimeout(checkDay, new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1) - now + 50)
}
const toggleManual = () => {
  manual.value = !manual.value
  manualTime.value = ''
  chosenKey.value = ''
}
const toggleExpanded = () => {
  expanded.value = !expanded.value
  if (!displayedItems.value.some((it) => it.key === chosenKey.value)) chosenKey.value = ''
}

const clearLocks = () => {
  lockTimers.forEach((timer) => clearTimeout(timer))
  lockTimers.clear()
  Object.keys(pendingKeys).forEach((key) => delete pendingKeys[key])
}

const showUndoToast = (record) => {
  let undone = false
  const toast = ElMessage({
    type: 'success',
    duration: 6000,
    message: h('span', { style: { display: 'inline-flex', alignItems: 'center', gap: '4px' } }, [
      h(
        'span',
        null,
        t('schedule.quickRecord.recorded', {
          name: record.itemName,
          time: splitRecordedAt(record.recordedAt).date === today.value ? timeOf(record.recordedAt) : record.recordedAt.slice(0, 16),
        }),
      ),
      h(
        'button',
        {
          type: 'button',
          style: {
            marginLeft: '10px',
            padding: '0 4px',
            border: 'none',
            background: 'transparent',
            color: 'var(--color-brand, #8a5a3b)',
            fontWeight: '600',
            fontSize: 'inherit',
            textDecoration: 'underline',
            cursor: 'pointer',
          },
          onClick: () => {
            if (undone) return
            undone = true
            removeRecord(record, true)
            toast?.close?.()
          },
        },
        t('schedule.quickRecord.undo'),
      ),
    ]),
  })
}

const onTap = (item) => {
  checkDay()
  if (manual.value) chosenKey.value = item.key
  else createRecord(item)
}
const submitManual = () => {
  if (writingManual.value || !chosenItem.value) return
  const at = recordTime(day.value, manualTime.value)
  if (!at) return ElMessage.warning(t(manualTime.value ? 'schedule.quickRecord.future' : 'schedule.quickRecord.pickTime'))
  createRecord(chosenItem.value, at)
}
const createRecord = async (item, recordedAt) => {
  if (pendingKeys[item.key]) return
  const current = session
  pendingKeys[item.key] = true
  if (recordedAt) writingManual.value = true
  const started = Date.now()
  try {
    const body = { itemKey: item.key, itemName: item.name }
    if (recordedAt) body.recordedAt = recordedAt
    const saved = await scheduleRecordApi.create(body, ulid().toLowerCase())
    if (!saved?.id) return
    const duplicate = saved.created === false || dayRecords.value.some((r) => r.id === saved.id)
    changed()
    if (current !== session) return
    if (duplicate) {
      ElMessage.info(t('schedule.quickRecord.duplicate'))
      return
    }
    if (recordedAt) {
      chosenKey.value = ''
      manualTime.value = ''
    }
    if (saved.created === true) showUndoToast(saved)
    else ElMessage.success(t('schedule.quickRecord.recorded', { name: saved.itemName, time: saved.recordedAt.slice(0, 16) }))
  } catch {
    // 拦截器提示错误，保留用户选中的项目和时间以便重试。
  } finally {
    if (current === session) {
      if (recordedAt) writingManual.value = false
      lockTimers.set(
        item.key,
        setTimeout(
          () => {
            delete pendingKeys[item.key]
            lockTimers.delete(item.key)
          },
          Math.max(0, 600 - (Date.now() - started)),
        ),
      )
    }
  }
}

// ---- 预设管理 ----
const startManage = () => {
  managing.value = true
  chosenKey.value = ''
  cancelEditTime()
  newName.value = ''
  editingKey.value = ''
  editingName.value = ''
}

const persist = () => saveItems(items.value)

const onAdd = () => {
  const result = addItem(items.value, newName.value)
  if (!result.ok) return showErr(result.code)
  items.value = result.items
  expanded.value = items.value.length > FAVORITE_COUNT
  newName.value = ''
  persist()
}

const startRename = (item) => {
  editingKey.value = item.key
  editingName.value = item.name
}

const cancelRename = () => {
  editingKey.value = ''
  editingName.value = ''
}

const confirmRename = (item) => {
  const result = renameItem(items.value, item.key, editingName.value)
  if (!result.ok) return showErr(result.code)
  items.value = result.items
  cancelRename()
  persist()
}

const onRemove = async (item) => {
  await ElMessageBox.confirm(t('schedule.quickRecord.removePresetMessage', { name: item.name }), t('common.deleteConfirm'), {
    type: 'warning',
    closeOnClickModal: true,
  })
  items.value = removeItem(items.value, item.key)
  persist()
  ElMessage.success(t('common.deleted'))
}

const move = (item, target) => {
  items.value = moveItem(items.value, item.key, target)
  persist()
}

const switchTab = (next) => {
  if (tab.value === next) return
  managing.value = false
  cancelEditTime()
  tab.value = next
  load()
}
const onFilter = () => {
  focusedId.value = null
  cancelEditTime()
}
const pickRange = (value) => {
  if (range.value === value) return
  range.value = value
  focusedDay.value = ''
  previewDay.value = ''
  baseReport.value = null
  onFilter()
  load()
}
const pickDay = (date) => {
  focusedDay.value = focusedDay.value === date ? '' : date
  onFilter()
}
const startEditTime = (r) => {
  editingId.value = r.id
  editingTime.value = r.recordedAt.slice(0, 16).replace(' ', 'T')
}
const cancelEditTime = () => {
  editingId.value = null
  editingTime.value = ''
}
const saveTime = async (r) => {
  if (savingTime.value) return
  const [date, time] = editingTime.value.split('T')
  const at = recordTime(date, time)
  if (!at) return ElMessage.warning(t('schedule.quickRecord.future'))
  if (at.slice(0, 16) === r.recordedAt.slice(0, 16)) return cancelEditTime()
  const current = session
  savingTime.value = true
  try {
    await scheduleRecordApi.update(r.id, { recordedAt: at })
    if (current === session) {
      cancelEditTime()
      focusedId.value = null
      if (focusedDay.value && date >= period.value.from && date <= period.value.to) focusedDay.value = date
      ElMessage.success(t('schedule.quickRecord.timeUpdated'))
    }
    changed()
  } catch {
    // 由拦截器提示，保留待保存时间。
  } finally {
    if (current === session) savingTime.value = false
  }
}
const removeRecord = async (r, undo = false) => {
  try {
    await scheduleRecordApi.remove(r.id)
    if (matchesFocus(r)) focusedId.value = null
    if (editingId.value === r.id) cancelEditTime()
    ElMessage.success(t(undo ? 'schedule.quickRecord.undone' : 'common.deleted'))
    changed()
  } catch {
    // 请求失败不移除原记录。
  }
}
const deleteRecord = async (r) => {
  await ElMessageBox.confirm(
    t('schedule.quickRecord.deleteAt', { name: r.itemName, time: r.recordedAt.slice(0, 16) }),
    t('common.deleteConfirm'),
    { type: 'warning', closeOnClickModal: true },
  )
  await removeRecord(r)
}

// 外层日历统一持有同一路由的外壳快照。仅返回标量，明细、报表与预设始终重新读取。
const draftFields = { day, manual, chosenKey, manualTime, expanded, tab, range, focusedId, focusedDay, selectedItemKey }
const readDraft = () => {
  if (!visible.value) return null
  return Object.fromEntries(Object.entries(draftFields).map(([name, field]) => [name, field.value]))
}
defineExpose({ readDraft })

const onClosed = () => {
  session++
  requestSeq++
  clearTimeout(midnight)
  clearLocks()
  window.removeEventListener('focus', checkDay)
  unbindWheel?.()
  unbindWheel = null
  baseReport.value = null
  dayRecords.value = []
}
watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    session++
    clearLocks()
    items.value = loadItems()
    managing.value = false
    cancelRename()
    cancelEditTime()
    savingTime.value = false
    writingManual.value = false
    today.value = ymd(new Date())
    const state = openRecordState(props, today.value, items.value)
    for (const [name, field] of Object.entries(draftFields)) field.value = state[name]
    previewDay.value = ''
    baseReport.value = null
    dayRecords.value = []
    checkDay()
    window.addEventListener('focus', checkDay)
    load()
  },
  { immediate: true },
)
onBeforeUnmount(onClosed)
</script>

<style scoped>
.qr-panel {
  --qr-wash: rgba(var(--color-brand-rgb), 0.08);
  --qr-highlight: rgba(var(--color-brand-rgb), 0.15);
  --qr-blue: #3d7294;
  color: var(--color-text);
  font-size: 14px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
  container-type: inline-size;
}
html.dark .qr-panel {
  --qr-blue: #95c7e7;
  color-scheme: dark;
}
.qr-panel button:not(.el-button) {
  cursor: pointer;
  font-family: inherit;
}
.qr-panel button:disabled:not(.el-button) {
  cursor: default;
  opacity: 0.5;
}
.qr-panel button:focus-visible,
.qr-time:focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: -2px;
}
.qr-header,
.qr-top,
.qr-private,
.qr-sub-head,
.qr-preset-tools,
.qr-add-row,
.qr-manage-row,
.qr-actions,
.qr-manual,
.qr-revise,
.qr-filter-row,
.qr-detail-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.qr-header {
  gap: 12px;
  padding-right: 26px;
  flex-wrap: wrap;
}
.qr-private,
.qr-hint,
.qr-empty,
.qr-day-head {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.qr-private {
  gap: 4px;
  font-weight: 400;
}
.qr-top,
.qr-sub-head,
.qr-manual,
.qr-filter-row,
.qr-revise {
  flex-wrap: wrap;
  justify-content: space-between;
}
.qr-top {
  padding-bottom: 12px;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: 12px;
}
.qr-date {
  font-size: 13px;
  font-weight: 600;
}
.qr-tabs {
  display: inline-flex;
  padding: 3px;
  border-radius: 12px;
  background: var(--qr-wash);
}
.qr-tab,
.qr-range,
.qr-link,
.qr-action,
.qr-chart-col {
  border: none;
  background: transparent;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.qr-tab,
.qr-range {
  border-radius: 9px;
  min-height: 34px;
  padding: 5px 15px;
}
.qr-tab[aria-pressed='true'] {
  background: var(--color-card);
  color: var(--color-brand);
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}
.qr-link,
.qr-action {
  display: inline-flex;
  justify-content: center;
  align-items: center;
  gap: 4px;
  min-height: 36px;
  border-radius: 8px;
  padding: 0 4px;
  color: var(--color-brand);
}
.qr-sub-head {
  min-height: 36px;
  margin: 4px 0 7px;
  row-gap: 0;
}
.qr-chips {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.qr-chip {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  text-align: left;
  gap: 5px 9px;
  min-height: 82px;
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-card);
  color: var(--color-text);
  transition:
    background 0.16s ease,
    border-color 0.16s ease,
    transform 0.1s ease;
}
.qr-chip.selected {
  background: var(--qr-highlight);
  border-color: var(--color-brand);
}
.qr-chip:active:not(:disabled) {
  transform: scale(0.98);
}
.qr-chip-name,
.qr-name,
.qr-choice {
  font-size: 14px;
  min-width: 0;
  overflow-wrap: anywhere;
  line-height: 1.45;
}
.qr-chip-name {
  font-weight: 600;
}
.qr-chip-count,
.qr-rank.favorite {
  font-size: 12px;
  color: var(--qr-blue);
  background: rgba(64, 120, 160, 0.12);
  padding: 2px 7px;
  border-radius: 20px;
}
.qr-chip-count {
  white-space: nowrap;
}
.qr-icon {
  font-size: 21px;
  color: var(--qr-blue);
}
.qr-previous {
  grid-column: 2/-1;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.qr-preset-tools {
  margin: 4px 0;
  flex-wrap: wrap;
  row-gap: 0;
}
.qr-link.manage {
  margin-left: auto;
  color: var(--color-text-secondary);
}
.qr-manual {
  padding: 12px;
  margin: 4px 0 10px;
  background: var(--qr-wash);
  border-radius: 12px;
}
.qr-choice {
  flex: 1 1 120px;
  font-size: 13px;
  color: var(--color-brand);
  font-weight: 600;
}
.qr-manual label {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}
.qr-time {
  min-width: 0;
  max-width: 100%;
  min-height: 36px;
  padding: 4px 8px;
  font: inherit;
  font-size: 14px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text);
}
.qr-add-row .el-input {
  min-width: 0;
}
.qr-name {
  flex: 1;
}
.qr-manage-row,
.qr-detail-row {
  min-height: 46px;
  padding: 4px;
  border-bottom: 1px solid var(--color-border);
}
.qr-manage-row:last-of-type,
.qr-detail-row:last-child {
  border-bottom: 0;
}
.qr-rank {
  width: 26px;
  text-align: center;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.qr-actions {
  gap: 0;
}
.qr-action {
  width: 36px;
  padding: 0;
  color: var(--color-text-secondary);
  font-size: 16px;
}
.qr-action.danger {
  color: var(--el-color-danger);
}
.qr-filter-row {
  gap: 4px;
  margin: 8px 0;
}
.qr-filter-row:first-child {
  justify-content: flex-start;
}
.qr-range {
  padding: 5px 10px;
  font-size: 12px;
}
.qr-range[aria-pressed='true'] {
  background: var(--qr-highlight);
  color: var(--color-brand);
  font-weight: 600;
}
.qr-filter {
  width: min(190px, 100%);
}
.qr-kpis {
  display: grid;
  grid-template-columns: 1fr 1fr 1.5fr;
  gap: 6px;
  margin: 14px 0;
  padding: 12px 0;
  border-radius: 12px;
  background: var(--qr-wash);
}
.qr-kpi {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  font-size: 12px;
  text-align: center;
  color: var(--color-text-secondary);
}
.qr-kpi + .qr-kpi {
  border-left: 1px solid var(--color-border);
}
.qr-kpi strong {
  color: var(--color-text);
  font-size: 18px;
  line-height: 1.3;
}
.qr-kpi .qr-recent {
  font-size: 14px;
  line-height: 1.65;
}
.qr-chart-scroll {
  overflow: auto hidden;
  scrollbar-width: none;
  overscroll-behavior-x: contain;
}
.qr-chart-scroll::-webkit-scrollbar {
  display: none;
}
.qr-chart-cols {
  display: flex;
  align-items: flex-end;
  min-width: 100%;
  gap: 2px;
}
.qr-chart-col {
  display: flex;
  flex: 1 0 40px;
  align-items: center;
  flex-direction: column;
  gap: 4px;
  padding: 5px 1px;
  border-radius: 8px;
  font-variant-numeric: tabular-nums;
}
.qr-chart-bar-wrap {
  display: flex;
  align-items: flex-end;
  justify-content: center;
  width: 100%;
  height: 68px;
  border-bottom: 1px solid var(--color-border);
}
.qr-chart-bar {
  background: var(--qr-blue);
  opacity: 0.65;
  width: 38%;
  max-width: 22px;
  border-radius: 5px 5px 0 0;
}
.qr-chart-col[aria-pressed='true'] {
  background: var(--qr-highlight);
  color: var(--color-brand);
  font-weight: 600;
}
.qr-chart-col[aria-pressed='true'] .qr-chart-bar {
  opacity: 1;
  background: var(--color-brand);
}
.qr-chart-label {
  font-size: 11px;
  white-space: nowrap;
}
.qr-empty {
  text-align: center;
  padding: 16px 0;
}
.qr-loading {
  min-height: 90px;
}
.qr-detail {
  border-top: 1px solid var(--color-border);
  margin-top: 10px;
  padding-top: 4px;
}
.qr-day-head {
  font-weight: 600;
  margin-top: 8px;
}
.qr-detail-time {
  width: 50px;
  color: var(--qr-blue);
  font-weight: 600;
  font-size: 13px;
}
.qr-detail-row.targeted {
  background: var(--qr-highlight);
  border-radius: 10px;
  border-color: transparent;
  scroll-margin-block: 24px;
}
.qr-revise {
  width: 100%;
  min-width: 0;
}
.qr-revise .qr-name {
  flex-basis: 100px;
}
@media (hover: hover) {
  .qr-chip:hover:not(:disabled) {
    border-color: var(--color-brand);
    background: var(--qr-wash);
  }
  .qr-action:hover:not(:disabled),
  .qr-range:hover,
  .qr-chart-col:hover,
  .qr-link:hover {
    background: var(--qr-wash);
  }
}
@container (max-width:440px) {
  .qr-chip {
    grid-template-columns: auto minmax(0, 1fr);
    padding: 10px;
    gap: 4px 7px;
    align-content: start;
  }
  .qr-chip-count,
  .qr-previous {
    grid-column: 1/-1;
    justify-self: start;
  }
  .qr-chip-count {
    padding: 0;
    background: none;
  }
  .qr-icon {
    font-size: 18px;
  }
  .qr-chart-col {
    flex-basis: calc((100% - 12px) / 7);
    min-width: 34px;
  }
  .qr-actions .qr-action {
    width: 38px;
    min-height: 40px;
  }
  .qr-manage-row {
    flex-wrap: wrap;
    gap: 4px;
  }
  .qr-manage-row .qr-name {
    flex-basis: 100px;
  }
  .qr-manage-row .qr-actions {
    margin-left: auto;
  }
  .qr-manage-row .el-input {
    flex: 1;
    min-width: 0;
  }
  .qr-manual .qr-choice {
    flex-basis: 100%;
  }
  .qr-manual label {
    flex: 1;
  }
  .qr-manual .qr-time {
    font-size: 16px;
  }
  .qr-filter {
    width: 100%;
  }
  .qr-revise .qr-name {
    flex-basis: 100%;
  }
}
@container (max-width:315px) {
  .qr-tab {
    padding-inline: 10px;
  }
  .qr-chips {
    gap: 6px;
  }
  .qr-chart-label {
    font-size: 10px;
  }
  .qr-kpi .qr-recent {
    font-size: 12px;
  }
  .qr-manual .el-button {
    width: 100%;
  }
}
</style>
