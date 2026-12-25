<!-- 日程「记一笔」面板:顶部两个页签(记一笔 / 报表)。
     记一笔页:预设事件 chip 点一下就在当前时间记一条(按钮锁 600ms + ulid 幂等键 + 服务端 2 秒防抖),
     成功后弹可撤回 toast;下方是今日记录与预设清单管理(只影响预设,不动历史记录)。
     报表页:范围(近 7 天 / 近 30 天 / 本月)+ 事件筛选,KPI、每日次数纯 CSS 柱图、按日分组明细(改时间 / 删除)。
     记录个人私有,全部接口需登录。 -->
<template>
  <el-dialog v-model="visible" append-to-body class="dialog-md" :title="$t('schedule.quickRecord.title')" @closed="onClosed">
    <div class="qr-tabs" role="tablist">
      <button
        type="button"
        role="tab"
        class="qr-tab"
        :class="{ active: tab === 'record' }"
        :aria-selected="tab === 'record'"
        @click="switchTab('record')"
      >
        {{ $t('schedule.quickRecord.tabRecord') }}
      </button>
      <button
        type="button"
        role="tab"
        class="qr-tab"
        :class="{ active: tab === 'report' }"
        :aria-selected="tab === 'report'"
        @click="switchTab('report')"
      >
        {{ $t('schedule.quickRecord.tabReport') }}
      </button>
    </div>

    <!-- ------------------------------ 记一笔 ------------------------------ -->
    <div v-if="tab === 'record'" class="qr-record">
      <template v-if="!managing">
        <div class="qr-chips">
          <button
            v-for="item in items"
            :key="item.key"
            type="button"
            class="qr-chip"
            :class="{ pending: pendingKeys[item.key] }"
            :disabled="pendingKeys[item.key]"
            @click="onTap(item)"
          >
            <span class="qr-chip-name">{{ item.name }}</span>
            <span v-if="todayCounts[item.key]" class="qr-chip-count">{{ todayCounts[item.key] }}</span>
          </button>
          <div v-if="!items.length" class="qr-empty">{{ $t('schedule.quickRecord.noItems') }}</div>
        </div>

        <div class="qr-sub-head">
          <span class="section-label">{{ $t('schedule.quickRecord.todayRecords') }}</span>
          <el-button size="small" text @click="startManage">{{ $t('schedule.quickRecord.manage') }}</el-button>
        </div>
        <div v-if="todayRecords.length" class="qr-today">
          <div v-for="r in todayRecords" :key="r.id" class="qr-today-row">
            <span class="qr-today-time">{{ timeOf(r.recordedAt) }}</span>
            <span class="qr-today-name">{{ r.itemName }}</span>
            <el-button size="small" text type="danger" :aria-label="$t('schedule.quickRecord.undo')" @click="deleteToday(r)">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>
        <div v-else class="qr-empty">{{ $t('schedule.quickRecord.todayEmpty') }}</div>
      </template>

      <template v-else>
        <div class="qr-add-row">
          <el-input
            v-model="newName"
            size="small"
            :maxlength="MAX_NAME_LENGTH"
            :placeholder="$t('schedule.quickRecord.addPlaceholder')"
            @keyup.enter="onAdd"
          />
          <el-button size="small" type="primary" :disabled="items.length >= MAX_ITEMS" @click="onAdd">
            {{ $t('schedule.quickRecord.add') }}
          </el-button>
        </div>
        <div class="qr-manage-list">
          <div v-for="item in items" :key="item.key" class="qr-manage-row">
            <el-input
              v-if="editingKey === item.key"
              v-model="editingName"
              size="small"
              :maxlength="MAX_NAME_LENGTH"
              @keyup.enter="confirmRename(item)"
              @keyup.esc="cancelRename"
            />
            <span v-else class="qr-manage-name">{{ item.name }}</span>
            <span class="qr-manage-actions">
              <template v-if="editingKey === item.key">
                <el-button size="small" text type="primary" :aria-label="$t('common.save')" @click="confirmRename(item)">
                  <el-icon><Check /></el-icon>
                </el-button>
                <el-button size="small" text :aria-label="$t('common.cancel')" @click="cancelRename">
                  <el-icon><Close /></el-icon>
                </el-button>
              </template>
              <template v-else>
                <el-button size="small" text :aria-label="$t('common.edit')" @click="startRename(item)">
                  <el-icon><Edit /></el-icon>
                </el-button>
                <el-button size="small" text type="danger" :aria-label="$t('common.delete')" @click="onRemove(item)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </template>
            </span>
          </div>
          <div v-if="!items.length" class="qr-empty">{{ $t('schedule.quickRecord.noItems') }}</div>
        </div>
        <div class="qr-manage-foot">
          <span class="qr-hint">{{ $t('schedule.quickRecord.manageHint', { max: MAX_ITEMS }) }}</span>
          <el-button size="small" type="primary" @click="managing = false">{{ $t('schedule.quickRecord.done') }}</el-button>
        </div>
      </template>
    </div>

    <!-- ------------------------------ 报表 ------------------------------ -->
    <div v-else v-loading="reportLoading" class="qr-report">
      <div class="qr-filter-row">
        <el-radio-group v-model="range" size="small" @change="onRangeChange">
          <el-radio-button value="7">{{ $t('schedule.quickRecord.range7') }}</el-radio-button>
          <el-radio-button value="30">{{ $t('schedule.quickRecord.range30') }}</el-radio-button>
          <el-radio-button value="month">{{ $t('schedule.quickRecord.rangeMonth') }}</el-radio-button>
        </el-radio-group>
      </div>
      <div class="qr-item-chips">
        <button type="button" class="qr-chip is-filter" :class="{ active: !selectedItemKey }" @click="pickItem('')">
          {{ $t('schedule.quickRecord.allItems') }}
        </button>
        <button
          v-for="it in filterChips"
          :key="it.itemKey"
          type="button"
          class="qr-chip is-filter"
          :class="{ active: selectedItemKey === it.itemKey }"
          @click="pickItem(it.itemKey)"
        >
          {{ it.itemName }}
        </button>
      </div>

      <div class="qr-kpis">
        <div class="qr-kpi">
          <span class="qr-kpi-value">{{ report?.total ?? 0 }}</span>
          <span class="qr-kpi-label">{{ $t('schedule.quickRecord.kpiTotal') }}</span>
        </div>
        <div class="qr-kpi">
          <span class="qr-kpi-value">{{ report?.activeDays ?? 0 }}</span>
          <span class="qr-kpi-label">{{ $t('schedule.quickRecord.kpiActiveDays') }}</span>
        </div>
        <div class="qr-kpi">
          <span class="qr-kpi-value is-time">{{ lastTime || '—' }}</span>
          <span class="qr-kpi-label">{{ $t('schedule.quickRecord.kpiLast') }}</span>
        </div>
      </div>

      <div class="qr-chart">
        <div class="qr-chart-head">
          <span class="section-label">{{ $t('schedule.quickRecord.trend') }}</span>
          <span class="qr-readout" :class="{ idle: !hoverBar }">
            <template v-if="hoverBar">{{ hoverBar.date }} · {{ $t('schedule.quickRecord.times', { n: hoverBar.count }) }}</template>
          </span>
        </div>
        <div ref="chartEl" class="qr-chart-scroll">
          <div class="qr-chart-cols">
            <div v-for="(bar, i) in bars" :key="bar.key" class="qr-chart-col" @mouseenter="hoverIndex = i" @mouseleave="hoverIndex = -1">
              <div class="qr-chart-bar-wrap">
                <div class="qr-chart-bar" :style="{ height: bar.height }"></div>
              </div>
              <div class="qr-chart-label">{{ bar.label }}</div>
            </div>
          </div>
        </div>
        <div v-if="!report?.total" class="qr-empty">{{ $t('schedule.quickRecord.reportEmpty') }}</div>
      </div>

      <div class="qr-detail">
        <div class="section-label">{{ $t('schedule.quickRecord.details') }}</div>
        <template v-if="groups.length">
          <div v-for="g in groups" :key="g.date" class="qr-day-group">
            <div class="qr-day-head">{{ g.date }}</div>
            <div v-for="r in g.items" :key="r.id" class="qr-detail-row">
              <template v-if="editingId === r.id">
                <el-date-picker
                  v-model="editingTime"
                  type="datetime"
                  value-format="YYYY-MM-DD HH:mm:ss"
                  format="MM-DD HH:mm"
                  size="small"
                  :clearable="false"
                  :disabled-date="disableFuture"
                  class="qr-time-input"
                />
                <span class="qr-detail-name">{{ r.itemName }}</span>
                <span class="qr-detail-actions">
                  <el-button size="small" type="primary" :loading="savingTime" @click="saveTime(r)">
                    {{ $t('common.save') }}
                  </el-button>
                  <el-button size="small" :disabled="savingTime" @click="cancelEditTime">{{ $t('common.cancel') }}</el-button>
                </span>
              </template>
              <template v-else>
                <span class="qr-detail-time">{{ timeOf(r.recordedAt) }}</span>
                <span class="qr-detail-name">{{ r.itemName }}</span>
                <span class="qr-detail-actions">
                  <el-button size="small" text :aria-label="$t('schedule.quickRecord.editTime')" @click="startEditTime(r)">
                    <el-icon><Edit /></el-icon>
                  </el-button>
                  <el-button size="small" text type="danger" :aria-label="$t('common.delete')" @click="deleteRecord(r)">
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </span>
              </template>
            </div>
          </div>
        </template>
        <div v-else class="qr-empty">{{ $t('schedule.quickRecord.noDetails') }}</div>
      </div>
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, h, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Check, Close, Delete, Edit } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from '@/utils/overlayFeedback'
import { scheduleRecordApi } from '@/api'
import { bindHorizontalWheel } from '@/utils/horizontalWheel'
import {
  MAX_ITEMS,
  MAX_NAME_LENGTH,
  addItem,
  countByItem,
  groupByDay,
  loadItems,
  rangeOf,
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
  /** 打开时定位的页签:record(默认)/ report */
  initialTab: { type: String, default: 'record' },
  /** 打开报表页时预选的事件 key(从月历/当日/清单的记录行点进来) */
  initialItemKey: { type: String, default: '' },
  /** 预选事件的名称(该事件在范围内没有记录时用于筛选项显示) */
  initialItemName: { type: String, default: '' },
})
const emit = defineEmits(['update:modelValue', 'changed'])
const { t } = useI18n()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

const tab = ref('record')
const items = ref([])
const managing = ref(false)
const newName = ref('')
const editingKey = ref('')
const editingName = ref('')

const today = ref('')
const todayRecords = ref([])
const pendingKeys = reactive({})
const lockTimers = new Map()
/** 前端按钮锁:同事件点击后至少冷却这么久,连点/双击都不会重复发请求 */
const MIN_LOCK_MS = 600

const range = ref('7')
const selectedItemKey = ref('')
const report = ref(null)
const reportLoading = ref(false)
const filterItems = ref([])
const hoverIndex = ref(-1)

const editingId = ref(null)
const editingTime = ref('')
const savingTime = ref(false)

const chartEl = ref(null)
let unbindWheel = null
let todaySeq = 0
let reportSeq = 0

const todayCounts = computed(() => countByItem(todayRecords.value))
const bars = computed(() => trendBars(report.value?.days || []))
const hoverBar = computed(() => (hoverIndex.value >= 0 ? bars.value[hoverIndex.value] : null))
const groups = computed(() => groupByDay(report.value?.records || []))
const lastTime = computed(() => {
  const value = report.value?.lastRecordedAt
  if (!value) return ''
  const { date, time } = splitRecordedAt(value)
  return `${date.slice(5)} ${time}`
})
const filterChips = computed(() => {
  const list = filterItems.value.map((it) => ({ itemKey: it.itemKey, itemName: it.itemName }))
  const key = selectedItemKey.value
  if (key && !list.some((it) => it.itemKey === key)) {
    const name = (report.value?.items || []).find((it) => it.itemKey === key)?.itemName || props.initialItemName || key
    list.push({ itemKey: key, itemName: name })
  }
  return list
})

const ERR_KEY = {
  empty: 'nameEmpty',
  tooLong: 'nameTooLong',
  duplicate: 'nameDuplicate',
  full: 'itemsFull',
  missing: 'nameEmpty',
}
const showErr = (code) => ElMessage.warning(t('schedule.quickRecord.' + (ERR_KEY[code] || 'nameEmpty')))

// ---- 数据加载 ----
const loadToday = async () => {
  const seq = ++todaySeq
  try {
    const list = await scheduleRecordApi.list({ from: today.value, to: today.value })
    if (seq !== todaySeq) return
    todayRecords.value = Array.isArray(list) ? list : []
  } catch (e) {
    // 错误提示由 request 拦截器统一给出
  }
}

const loadReport = async () => {
  const seq = ++reportSeq
  reportLoading.value = true
  hoverIndex.value = -1
  try {
    const { from, to } = rangeOf(range.value)
    // 先拿未筛选的一份:既供「全部」展示,也作为事件筛选 chip 的全集
    const base = await scheduleRecordApi.report({ from, to })
    if (seq !== reportSeq) return
    filterItems.value = Array.isArray(base?.items) ? base.items : []
    if (selectedItemKey.value) {
      const filtered = await scheduleRecordApi.report({ from, to, itemKey: selectedItemKey.value })
      if (seq !== reportSeq) return
      report.value = filtered
    } else {
      report.value = base
    }
  } catch (e) {
    // 失败保留上一份展示
  } finally {
    if (seq === reportSeq) reportLoading.value = false
  }
}

// ---- 记一笔 ----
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
      h('span', null, t('schedule.quickRecord.recorded', { name: record.itemName, time: timeOf(record.recordedAt) })),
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
            undoRecord(record)
            toast?.close?.()
          },
        },
        t('schedule.quickRecord.undo'),
      ),
    ]),
  })
}

const undoRecord = async (record) => {
  try {
    await scheduleRecordApi.remove(record.id)
    todayRecords.value = todayRecords.value.filter((r) => r.id !== record.id)
    if (report.value) loadReport()
    emit('changed')
    ElMessage.success(t('schedule.quickRecord.undone'))
  } catch (e) {
    // 失败提示由拦截器给出
  }
}

const onTap = async (item) => {
  if (pendingKeys[item.key]) return
  pendingKeys[item.key] = true
  const started = Date.now()
  try {
    const created = await scheduleRecordApi.create({ itemKey: item.key, itemName: item.name }, ulid().toLowerCase())
    if (!created?.id) return
    // 服务端 2 秒防抖可能返回刚记过的那条:按 id 去重,不重复插入今日列表
    if (!todayRecords.value.some((r) => r.id === created.id)) {
      const createdDate = splitRecordedAt(created.recordedAt).date
      if (createdDate === today.value) todayRecords.value = [created, ...todayRecords.value]
    }
    if (report.value) loadReport()
    emit('changed')
    showUndoToast(created)
  } catch (e) {
    // 失败提示由拦截器给出;按钮锁在 finally 里按最短冷却时间释放
  } finally {
    const remain = Math.max(0, MIN_LOCK_MS - (Date.now() - started))
    clearTimeout(lockTimers.get(item.key))
    lockTimers.set(
      item.key,
      setTimeout(() => {
        delete pendingKeys[item.key]
        lockTimers.delete(item.key)
      }, remain),
    )
  }
}

/** 今日记录行的删除:与撤回等价,不弹二次确认 */
const deleteToday = async (r) => {
  try {
    await scheduleRecordApi.remove(r.id)
    todayRecords.value = todayRecords.value.filter((x) => x.id !== r.id)
    if (report.value) loadReport()
    emit('changed')
    ElMessage.success(t('common.deleted'))
  } catch (e) {
    // 失败提示由拦截器给出
  }
}

// ---- 预设管理 ----
const startManage = () => {
  managing.value = true
  newName.value = ''
  editingKey.value = ''
  editingName.value = ''
}

const persist = () => saveItems(items.value)

const onAdd = () => {
  const result = addItem(items.value, newName.value)
  if (!result.ok) return showErr(result.code)
  items.value = result.items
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

// ---- 报表 ----
const switchTab = (next) => {
  if (tab.value === next) return
  tab.value = next
  if (next === 'report') {
    loadReport()
    bindChartWheel()
  } else {
    loadToday()
  }
}

const onRangeChange = () => {
  loadReport()
}

const pickItem = (key) => {
  if (selectedItemKey.value === key) return
  selectedItemKey.value = key
  loadReport()
}

const bindChartWheel = async () => {
  await nextTick()
  unbindWheel?.()
  unbindWheel = tab.value === 'report' && chartEl.value ? bindHorizontalWheel(chartEl.value) : null
}

const startEditTime = (r) => {
  editingId.value = r.id
  editingTime.value = String(r.recordedAt || '')
}

const cancelEditTime = () => {
  editingId.value = null
  editingTime.value = ''
}

/** 只允许改到今天及以前(后端另有 +2 分钟钟差容忍) */
const disableFuture = (date) => ymd(date) > ymd(new Date())

const saveTime = async (r) => {
  if (!editingTime.value) return
  savingTime.value = true
  try {
    await scheduleRecordApi.update(r.id, { recordedAt: editingTime.value })
    cancelEditTime()
    ElMessage.success(t('schedule.quickRecord.timeUpdated'))
    emit('changed')
    await Promise.all([loadToday(), report.value ? loadReport() : Promise.resolve()])
  } catch (e) {
    // 失败提示由拦截器给出
  } finally {
    savingTime.value = false
  }
}

const deleteRecord = async (r) => {
  await ElMessageBox.confirm(t('schedule.quickRecord.deleteMessage', { name: r.itemName }), t('common.deleteConfirm'), {
    type: 'warning',
    closeOnClickModal: true,
  })
  try {
    await scheduleRecordApi.remove(r.id)
    ElMessage.success(t('common.deleted'))
    emit('changed')
    await Promise.all([loadToday(), report.value ? loadReport() : Promise.resolve()])
  } catch (e) {
    // 失败提示由拦截器给出
  }
}

const onClosed = () => {
  clearLocks()
  unbindWheel?.()
  unbindWheel = null
  managing.value = false
  cancelRename()
  cancelEditTime()
  hoverIndex.value = -1
  report.value = null
  filterItems.value = []
  todayRecords.value = []
}

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    items.value = loadItems()
    managing.value = false
    cancelRename()
    cancelEditTime()
    today.value = ymd(new Date())
    tab.value = props.initialTab === 'report' ? 'report' : 'record'
    range.value = '7'
    selectedItemKey.value = props.initialItemKey || ''
    hoverIndex.value = -1
    report.value = null
    filterItems.value = []
    loadToday()
    if (tab.value === 'report') {
      loadReport()
      bindChartWheel()
    }
  },
)

onBeforeUnmount(() => {
  clearLocks()
  unbindWheel?.()
})
</script>

<style scoped>
.qr-tabs {
  display: flex;
  gap: 6px;
  margin-bottom: 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--color-border);
}
.qr-tab {
  padding: 4px 14px;
  border: none;
  border-radius: 999px;
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 13px;
  cursor: pointer;
  transition:
    background 0.15s ease,
    color 0.15s ease;
}
.qr-tab:hover {
  color: var(--color-text);
  background: rgba(var(--color-brand-rgb), 0.1);
}
.qr-tab.active {
  background: rgba(var(--color-brand-rgb), 0.16);
  color: var(--color-brand);
  font-weight: 600;
}
.qr-chips,
.qr-item-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.qr-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-card);
  color: var(--color-text);
  font-size: 13px;
  line-height: 1.2;
  cursor: pointer;
  transition:
    background 0.15s ease,
    border-color 0.15s ease,
    transform 0.1s ease;
}
.qr-chip:hover:not(:disabled) {
  border-color: var(--color-brand);
  background: rgba(var(--color-brand-rgb), 0.08);
}
.qr-chip:active:not(:disabled) {
  transform: scale(0.97);
}
.qr-chip:disabled,
.qr-chip.pending {
  opacity: 0.55;
  cursor: default;
}
.qr-chip-count {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: rgba(var(--color-brand-rgb), 0.18);
  color: var(--color-brand);
  font-size: 11px;
  line-height: 18px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}
.qr-chip.is-filter.active {
  border-color: var(--color-brand);
  background: rgba(var(--color-brand-rgb), 0.16);
  color: var(--color-brand);
  font-weight: 600;
}
.qr-sub-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 14px 0 6px;
}
.qr-sub-head .section-label {
  margin: 0;
}
.qr-today {
  display: flex;
  flex-direction: column;
  max-height: 190px;
  overflow-y: auto;
}
.qr-today-row,
.qr-detail-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 2px;
  border-bottom: 1px dashed var(--color-border);
  min-height: 32px;
}
.qr-today-row:last-child,
.qr-detail-row:last-child {
  border-bottom: none;
}
.qr-today-time,
.qr-detail-time {
  flex-shrink: 0;
  width: 44px;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.qr-today-name,
.qr-detail-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  word-break: break-word;
}
.qr-manage-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
}
.qr-add-row {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
}
.qr-manage-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 250px;
  overflow-y: auto;
}
.qr-manage-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  padding: 2px 2px;
  border-bottom: 1px dashed var(--color-border);
}
.qr-manage-actions {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
}
.qr-manage-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
}
.qr-hint {
  color: var(--color-text-secondary);
  font-size: 12px;
  line-height: 1.4;
}
.qr-empty {
  padding: 12px 0;
  color: var(--color-text-secondary);
  font-size: 12px;
  text-align: center;
}
/* ---------------- 报表 ---------------- */
.qr-report {
  min-height: 120px;
}
.qr-filter-row {
  margin-bottom: 8px;
}
.qr-kpis {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin: 12px 0;
}
.qr-kpi {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 8px 6px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: rgba(var(--color-brand-rgb), 0.05);
}
.qr-kpi-value {
  color: var(--color-text);
  font-size: 18px;
  font-weight: 600;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}
.qr-kpi-value.is-time {
  font-size: 13px;
  line-height: 22px;
}
.qr-kpi-label {
  color: var(--color-text-secondary);
  font-size: 11px;
}
.qr-chart-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 22px;
  margin-bottom: 6px;
}
.qr-chart-head .section-label {
  margin: 0;
}
.qr-readout {
  color: var(--color-text);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.qr-readout.idle {
  visibility: hidden;
}
.qr-chart-scroll {
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: none;
}
.qr-chart-scroll::-webkit-scrollbar {
  display: none;
}
.qr-chart-cols {
  display: flex;
  align-items: flex-end;
  gap: 6px;
  min-width: 100%;
  border-bottom: 1px solid var(--color-border);
}
.qr-chart-col {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  flex: 1 1 0;
  min-width: 24px;
}
.qr-chart-bar-wrap {
  display: flex;
  align-items: flex-end;
  justify-content: center;
  width: 100%;
  height: 100px;
}
.qr-chart-bar {
  width: 100%;
  max-width: 14px;
  border-radius: 3px 3px 0 0;
  background: var(--color-brand);
  transition: height 0.25s ease;
}
.qr-chart-col:hover .qr-chart-bar {
  filter: brightness(1.12);
}
.qr-chart-label {
  flex-shrink: 0;
  color: var(--color-text-secondary);
  font-size: 10.5px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.qr-detail {
  margin-top: 12px;
}
.qr-day-group + .qr-day-group {
  margin-top: 8px;
}
.qr-day-head {
  padding: 4px 2px;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.qr-detail-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.qr-time-input {
  width: 148px !important;
  flex-shrink: 0;
}
.qr-detail-row {
  flex-wrap: wrap;
}
@media (max-width: 768px) {
  .qr-chart-col {
    flex: 0 0 auto;
    min-width: 30px;
  }
}
</style>
