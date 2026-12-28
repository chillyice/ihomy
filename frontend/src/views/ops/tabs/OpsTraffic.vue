<template>
  <div class="filter-row">
    <el-date-picker v-model="trafficFilter.startDate" type="date" value-format="YYYY-MM-DD" :placeholder="$t('ops.startDate')" />
    <el-date-picker v-model="trafficFilter.endDate" type="date" value-format="YYYY-MM-DD" :placeholder="$t('ops.endDate')" />
    <el-button type="primary" @click="loadTraffic">{{ $t('ops.query') }}</el-button>
    <span class="desktop-hint traffic-hint">{{ $t('ops.trafficHint') }}</span>
  </div>
  <div v-loading="trafficLoading">
    <div v-if="traffic" class="stats-grid traffic-grid">
      <div
        v-for="c in trafficCards"
        :key="c.key"
        class="stat-card card stat-clickable"
        :title="$t('ops.clickDetail')"
        @click="openCard(c.key)"
      >
        <div class="stat-name">{{ c.name }}</div>
        <div class="stat-num">{{ traffic[c.key] ?? 0 }}</div>
      </div>
    </div>
    <el-empty v-if="traffic && !traffic.total" :description="$t('ops.traceEmpty')" :image-size="40" />
    <template v-if="traffic && traffic.total">
      <h4 class="ops-section-title" style="margin-top: 20px">{{ $t('ops.hourly') }}</h4>
      <div class="chart-wrap chart-hover-wrap">
        <svg :viewBox="`0 0 ${chartW} ${chartH}`" class="line-chart">
          <line
            v-for="(tk, i) in tYTicks"
            :key="'tg' + i"
            :x1="padL"
            :x2="chartW - padR"
            :y1="tk.y"
            :y2="tk.y"
            stroke="var(--color-border)"
            stroke-width="1"
            stroke-dasharray="3 3"
          />
          <text
            v-for="(tk, i) in tYTicks"
            :key="'tl' + i"
            :x="padL - 8"
            :y="tk.y + 4"
            text-anchor="end"
            fill="var(--color-text-secondary)"
            font-size="11"
          >
            {{ tk.label }}
          </text>
          <template v-for="(h, i) in traffic.hours" :key="'bar' + i">
            <rect :x="barX(i)" :y="barY(h.total)" :width="barW" :height="barH(h.total)" fill="#b88c6e" rx="2" />
            <rect v-if="h.failed" :x="barX(i)" :y="barY(h.failed)" :width="barW" :height="barH(h.failed)" fill="#b04a3a" rx="2" />
          </template>
          <text
            v-for="hx in [0, 3, 6, 9, 12, 15, 18, 21]"
            :key="'hx' + hx"
            :x="padL + (hx + 0.5) * barStep"
            :y="chartH - padB + 16"
            text-anchor="middle"
            fill="var(--color-text-secondary)"
            font-size="11"
          >
            {{ hx }}h
          </text>
          <rect
            v-if="tHoverIdx >= 0"
            class="tb-hover-col"
            :x="padL + tHoverIdx * barStep"
            :y="padT"
            :width="barStep"
            :height="chartH - padB - padT"
          />
          <rect
            v-for="(h, i) in traffic.hours"
            :key="'thv' + i"
            class="tb-col-hit"
            :x="padL + i * barStep"
            :y="padT"
            :width="barStep"
            :height="chartH - padB - padT"
            fill="transparent"
            @mouseenter="tHoverIdx = i"
            @mouseleave="tHoverIdx = -1"
            @click="openHour(i)"
          />
        </svg>
        <div class="chart-legend">
          <span class="legend-item"><span class="legend-dot" style="background: #b88c6e"></span>{{ $t('ops.trafficTotal') }}</span>
          <span class="legend-item"><span class="legend-dot" style="background: #b04a3a"></span>{{ $t('ops.trafficFailed') }}</span>
        </div>
        <div v-if="tHoverIdx >= 0 && traffic.hours[tHoverIdx]" class="chart-tooltip" :style="tTooltipStyle">
          <div class="ct-time">{{ String(traffic.hours[tHoverIdx].hour).padStart(2, '0') }}:00</div>
          <div class="ct-row">
            <span class="ct-dot" style="background: #b88c6e"></span>{{ $t('ops.trafficTotal') }}
            <b>{{ traffic.hours[tHoverIdx].total }}</b>
          </div>
          <div class="ct-row">
            <span class="ct-dot" style="background: #b04a3a"></span>{{ $t('ops.trafficFailed') }}
            <b>{{ traffic.hours[tHoverIdx].failed }}</b>
          </div>
        </div>
      </div>
      <h4 class="ops-section-title" style="margin-top: 20px">{{ $t('ops.topPaths') }}</h4>
      <el-table :data="traffic.topPaths" size="small" stripe class="path-table" @row-click="openPath">
        <el-table-column prop="path" :label="$t('ops.path')" min-width="280">
          <template #default="{ row }"
            ><span class="mono">{{ row.path }}</span></template
          >
        </el-table-column>
        <el-table-column prop="count" :label="$t('ops.reqCount')" width="110" />
        <el-table-column prop="failed" :label="$t('ops.trafficFailed')" width="110" />
        <el-table-column prop="avgCostMs" :label="$t('ops.trafficAvgCost')" width="130" />
      </el-table>
    </template>
  </div>

  <!-- 产品统计(咔哒 / 比特口袋):独立区域,默认全部历史,可按日/周/月/年查看 -->
  <div v-loading="productLoading" class="product-section">
    <h4 class="ops-section-title">{{ $t('ops.productTitle') }}</h4>
    <div class="filter-row product-filter">
      <el-radio-group v-model="productRange" size="small" @change="loadProducts">
        <el-radio-button v-for="r in productRanges" :key="r.value" :value="r.value">{{ $t(r.labelKey) }}</el-radio-button>
      </el-radio-group>
      <span class="traffic-hint">{{ productRangeHint }}</span>
    </div>
    <div class="stats-grid product-grid">
      <div v-for="c in productCards" :key="c.key" class="stat-card card">
        <div class="stat-name">{{ c.name }}</div>
        <div class="stat-num">{{ c.value }}</div>
      </div>
    </div>
    <el-table v-if="productBuckets.length" :data="productBuckets" size="small" stripe border class="path-table product-table">
      <el-table-column prop="period" :label="$t('ops.productPeriod')" width="150" />
      <el-table-column v-for="p in productDefs" :key="p.key" :label="$t('ops.' + p.nameKey)" align="center">
        <el-table-column :label="$t('ops.productViews')" width="110" align="center">
          <template #default="{ row }">{{ row.items[p.key]?.views ?? 0 }}</template>
        </el-table-column>
        <el-table-column :label="$t('ops.productDownloads')" width="110" align="center">
          <template #default="{ row }">{{ row.items[p.key]?.downloads ?? 0 }}</template>
        </el-table-column>
      </el-table-column>
    </el-table>
    <el-empty v-else :description="$t('ops.traceEmpty')" :image-size="40" />
  </div>

  <!-- 下钻明细:卡片/柱状图/接口行点击 → 该口径下的原始访问记录(TID 可跳详细日志) -->
  <el-dialog v-model="detail.visible" :title="detail.title" class="dialog-xl" append-to-body>
    <div v-loading="detail.loading" class="traffic-detail">
      <el-button v-if="detail.back" text size="small" class="detail-back" @click="detail.back()">← {{ $t('ops.detailBack') }}</el-button>
      <el-alert
        v-if="detail.mode === 'entries' && detail.truncated"
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 10px"
        :title="$t('ops.detailTruncated', { n: detail.count })"
      />
      <el-table v-if="detail.mode === 'rows'" :data="detail.rows" size="small" stripe border class="path-table" @row-click="drillRow">
        <el-table-column prop="key" :label="detail.kind === 'user' ? $t('ops.detailUser') : 'IP'" min-width="220">
          <template #default="{ row }"
            ><span class="mono">{{ row.key }}</span></template
          >
        </el-table-column>
        <el-table-column prop="count" :label="$t('ops.reqCount')" width="120" />
        <el-table-column prop="failed" :label="$t('ops.trafficFailed')" width="120" />
      </el-table>
      <el-table v-else :data="detail.entries" size="small" stripe border max-height="440">
        <el-table-column prop="time" :label="$t('ops.detailTime')" width="160">
          <template #default="{ row }"
            ><span class="mono">{{ row.time }}</span></template
          >
        </el-table-column>
        <el-table-column :label="$t('ops.path')" min-width="220" show-overflow-tooltip>
          <template #default="{ row }"
            ><span class="mono">{{ row.method }} {{ row.uri }}</span></template
          >
        </el-table-column>
        <el-table-column prop="user" :label="$t('ops.detailUser')" width="110" show-overflow-tooltip />
        <el-table-column prop="ip" label="IP" width="125" />
        <el-table-column :label="$t('ops.detailStatus')" width="90">
          <template #default="{ row }">
            <span :class="{ 'detail-failed': row.failed }">{{
              row.code === '-' || row.code === '0' ? row.status : row.status + '/' + row.code
            }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="costMs" :label="$t('ops.costTime')" width="100" />
        <el-table-column label="TID" width="152">
          <template #default="{ row }">
            <span v-a11y-click class="tid-link mono" :title="$t('ops.tidJump')" @click="jumpToTrace(row)">{{ row.tid }}</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { opsApi } from '@/api'
import { chartH, chartW, padB, padL, padR, padT } from '../opsChart'

const { t } = useI18n()

const emit = defineEmits(['navigate-trace'])

const traffic = ref(null)
const trafficLoading = ref(false)
const trafficFilter = reactive({ startDate: '', endDate: '' })
const productStats = ref(null)
const productLoading = ref(false)
const productRange = ref('all')
const productRanges = [
  { value: 'all', labelKey: 'ops.productRangeAll' },
  { value: 'day', labelKey: 'ops.productRangeDay' },
  { value: 'week', labelKey: 'ops.productRangeWeek' },
  { value: 'month', labelKey: 'ops.productRangeMonth' },
  { value: 'year', labelKey: 'ops.productRangeYear' },
]
const productDefs = [
  { key: 'kada', nameKey: 'productKada' },
  { key: 'bit_pouch', nameKey: 'productBitPouch' },
  { key: 'app', nameKey: 'productApp' },
]
// 产品统计(咔哒/比特口袋):访问=落地页打点,下载=安装包下载接口;独立于访问统计的日期筛选
const productCards = computed(() =>
  productDefs.flatMap((p) => {
    const stat = productStats.value?.products?.find((x) => x.key === p.key)
    return [
      {
        key: p.key + '-views',
        name: `${t('ops.' + p.nameKey)} · ${t('ops.productViews')}`,
        value: stat?.views ?? 0,
      },
      {
        key: p.key + '-downloads',
        name: `${t('ops.' + p.nameKey)} · ${t('ops.productDownloads')}`,
        value: stat?.downloads ?? 0,
      },
    ]
  }),
)
const productBuckets = computed(() => productStats.value?.buckets || [])
const productRangeHint = computed(() => {
  const d = productStats.value
  if (!d) return ''
  return d.startDate ? `${d.startDate} ~ ${d.endDate}` : d.endDate
})
const trafficCards = [
  { key: 'total', name: t('ops.trafficTotal') },
  { key: 'failed', name: t('ops.trafficFailed') },
  { key: 'slow', name: t('ops.trafficSlow') },
  { key: 'users', name: t('ops.trafficUsers') },
  { key: 'ips', name: t('ops.trafficIps') },
  { key: 'avgCostMs', name: t('ops.trafficAvgCost') },
]

// 访问统计 24 小时柱状图几何(总请求=暖棕柱,失败=底部红色叠层)
const barStep = (chartW - padL - padR) / 24
const barW = barStep * 0.55
const barX = (i) => padL + i * barStep + (barStep - barW) / 2
const tYMax = computed(() => Math.max(...(traffic.value?.hours || []).map((h) => h.total), 1))
const barH = (v) => ((chartH - padB - padT) * v) / tYMax.value
const barY = (v) => chartH - padB - barH(v)
const tYTicks = computed(() => {
  const ticks = []
  for (let i = 0; i <= 4; i++) {
    ticks.push({ y: chartH - padB - ((chartH - padB - padT) * i) / 4, label: Math.round((tYMax.value * i) / 4) })
  }
  return ticks
})
// 柱状图悬浮提示:整列拾取 + 高亮列 + 数值提示(与折线图同一套交互)
const tHoverIdx = ref(-1)
const tTooltipStyle = computed(() => {
  if (tHoverIdx.value < 0) return {}
  const ratio = Math.min(Math.max((padL + (tHoverIdx.value + 0.5) * barStep) / chartW, 0.15), 0.85)
  return { left: ratio * 100 + '%' }
})

const loadTraffic = async () => {
  trafficLoading.value = true
  try {
    const params = {
      startDate: trafficFilter.startDate || null,
      endDate: trafficFilter.endDate || null,
    }
    traffic.value = await opsApi.trafficStats(params)
  } finally {
    trafficLoading.value = false
  }
}

/** 产品统计(咔哒/比特口袋):按 全部/日/周/月/年 拉区间合计与分桶 */
const loadProducts = async () => {
  productLoading.value = true
  try {
    productStats.value = await opsApi.productStats({ range: productRange.value })
  } finally {
    productLoading.value = false
  }
}

// —— 下钻明细:卡片/柱状图/接口行点击 → 拉取对应原始访问记录 ——
const detail = reactive({
  visible: false,
  loading: false,
  mode: 'entries', // entries=访问记录表;rows=用户/IP 明细列表
  kind: '', // rows 模式下的类型:user / ip
  title: '',
  entries: [],
  rows: [],
  count: 0,
  truncated: false,
  back: null, // rows → entries 下钻后的返回回调
})

/** 按当前筛选日期 + 附加条件(hour/path/user/ip/type/sort)拉访问明细 */
const openEntries = async (filters, title, back = null) => {
  Object.assign(detail, { visible: true, loading: true, mode: 'entries', title, back, entries: [], count: 0, truncated: false })
  try {
    const res = await opsApi.trafficEntries({
      startDate: trafficFilter.startDate || null,
      endDate: trafficFilter.endDate || null,
      ...filters,
    })
    detail.entries = res.entries
    detail.count = res.count
    detail.truncated = res.truncated
  } finally {
    detail.loading = false
  }
}

/** 独立用户/独立 IP 卡片:直接展示聚合列表(点行继续下钻到该用户/IP 的记录) */
const openRows = (kind) => {
  Object.assign(detail, {
    visible: true,
    loading: false,
    mode: 'rows',
    kind,
    title: kind === 'user' ? t('ops.trafficUsers') : t('ops.trafficIps'),
    rows: (kind === 'user' ? traffic.value?.userList : traffic.value?.ipList) || [],
    back: null,
    count: 0,
    truncated: false,
  })
}

const openCard = (key) => {
  if (key === 'users') return openRows('user')
  if (key === 'ips') return openRows('ip')
  if (key === 'total') return openEntries({}, t('ops.trafficTotal'))
  if (key === 'failed') return openEntries({ type: 'failed' }, t('ops.trafficFailed'))
  if (key === 'slow') return openEntries({ type: 'slow' }, t('ops.trafficSlow'))
  if (key === 'avgCostMs') return openEntries({ type: 'slow', sort: 'cost' }, t('ops.detailCost'))
}

const drillRow = (row) => {
  openEntries(detail.kind === 'user' ? { user: row.key } : { ip: row.key }, `${detail.title} · ${row.key}`, () => openRows(detail.kind))
}

const openHour = (hour) => openEntries({ hour }, t('ops.detailHour', { hour }))

const openPath = (row) => openEntries({ path: row.path }, `${t('ops.detailPath')} · ${row.path}`)

/** 明细行 TID → 跳详细日志(复用操作日志的导航机制) */
const jumpToTrace = (row) => {
  detail.visible = false
  emit('navigate-trace', { tid: row.tid, date: (row.time || '').slice(0, 10) })
}

onMounted(() => {
  loadTraffic()
  loadProducts()
})
</script>

<style scoped>
.filter-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 16px;
  align-items: center;
}
.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 12px;
}
.stat-card {
  padding: 14px 16px;
  text-align: center;
}
.stat-clickable {
  cursor: pointer;
}
.stat-clickable:hover {
  transform: translateY(-2px);
}
.stat-name {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.stat-num {
  font-size: 24px;
  font-weight: 700;
  margin-top: 6px;
}
.chart-wrap {
  background: var(--color-card-2);
  border-radius: 10px;
  padding: 16px;
  position: relative;
}
.line-chart {
  width: 100%;
  height: auto;
  display: block;
}
.chart-tooltip {
  position: absolute;
  top: 26px;
  transform: translateX(-50%);
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 8px 12px;
  font-size: 12px;
  pointer-events: none;
  z-index: 5;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
  white-space: nowrap;
}
.ct-time {
  color: var(--color-text-secondary);
  margin-bottom: 4px;
}
.ct-row {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--color-text);
}
.ct-row b {
  font-variant-numeric: tabular-nums;
}
.ct-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}
.tb-hover-col {
  fill: rgba(184, 140, 110, 0.12);
  pointer-events: none;
}
.tb-col-hit {
  cursor: pointer;
}
/* 接口行 / 用户-IP 行可点击下钻 */
.path-table :deep(.el-table__row) {
  cursor: pointer;
}
.traffic-detail {
  min-height: 80px;
}
.detail-back {
  margin-bottom: 8px;
}
.detail-failed {
  color: #b04a3a;
  font-weight: 600;
}
.tid-link {
  color: var(--color-brand);
  cursor: pointer;
  font-size: 12px;
}
.tid-link:hover {
  text-decoration: underline;
}
.chart-legend {
  display: flex;
  gap: 20px;
  justify-content: center;
  margin-top: 8px;
}
.legend-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.legend-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
}
.mono {
  font-family: Consolas, Monaco, 'Courier New', monospace;
}
.ops-section-title {
  font-size: 14px;
  font-weight: 600;
  margin: 0 0 10px;
  color: var(--color-text);
}
.traffic-grid {
  grid-template-columns: repeat(6, 1fr);
}
.product-grid {
  grid-template-columns: repeat(4, 1fr);
  margin-bottom: 12px;
}
.product-section {
  margin-top: 24px;
  padding-top: 4px;
  border-top: 1px solid var(--color-border);
}
.product-filter {
  margin-bottom: 12px;
}
.traffic-hint {
  font-size: 12px;
  color: var(--color-text-secondary);
}
@media (max-width: 768px) {
  .traffic-grid {
    grid-template-columns: repeat(3, 1fr);
  }
  .product-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
