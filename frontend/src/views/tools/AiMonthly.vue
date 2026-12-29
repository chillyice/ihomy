<template>
  <section class="monthly">
    <details class="columns">
      <summary>{{ t('preview') }}</summary>
      <div v-for="(h, i) in table.headers" :key="i">
        <b>{{ h }}</b> · {{ t('emptyRate') }} {{ stats[i].rate }}%<small>{{ stats[i].example }}</small>
      </div>
    </details>
    <div class="pair">
      <label v-for="k in ['date', 'amount']" :key="k"
        >{{ t(k) }}
        <select v-model="opt[k]">
          <option :value="-1">{{ t('choose') }}</option>
          <option v-for="(h, i) in table.headers" :key="i" :value="i">{{ i + 1 }} · {{ h }}</option>
        </select>
      </label>
    </div>
    <div class="pair">
      <label>{{ t('unit') }}<input v-model.trim="opt.unit" maxlength="10" /></label>
      <label
        >{{ t('chart')
        }}<select v-model="opt.line">
          <option :value="false">{{ t('bar') }}</option>
          <option :value="true">{{ t('line') }}</option>
        </select></label
      >
    </div>
    <label class="toggle"><input v-model="opt.refunds" type="checkbox" />{{ t('refund') }}</label>
    <p v-if="issue" role="alert">{{ issue }}</p>
    <template v-else-if="report">
      <p>{{ subtitle }}</p>
      <canvas ref="canvas" :aria-label="t('chart')" @click="hit"></canvas>
      <small>{{ t('drill') }}</small>
      <details v-for="d in report.data" :key="d.month" :ref="(el) => (panels[d.month] = el)" @toggle="limits[d.month] = 30">
        <summary>{{ d.month }} · {{ d.value }} {{ opt.unit }} · {{ t('growth') }} {{ d.change ?? t('na') }}</summary>
        <div v-for="r in d.details.slice(0, limits[d.month] || 30)" :key="r.line" class="pair">
          <span>{{ t('row') }} {{ r.line }}</span
          ><b>{{ r.value }}</b>
        </div>
        <button v-if="d.details.length > (limits[d.month] || 30)" @click="limits[d.month] = (limits[d.month] || 30) + 30">
          {{ t('more') }}
        </button>
      </details>
      <div class="controls">
        <button @click="ask(summary)">{{ t('ask') }}</button
        ><button class="primary" :disabled="busy || !opt.unit" @click="generate">{{ t('report') }}</button>
      </div>
      <small>{{ t('exports') }}</small>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, reactive, watch, shallowRef, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import { aggregate, plot, word, workbook } from '@/utils/aiOffice/report'
const props = defineProps({ table: Object, options: Object, save: Function, ask: Function, busy: Boolean })
const stats = computed(() =>
  props.table.headers.map((h, i) => {
    let blank = 0
    const examples = []
    for (const { cells } of props.table.rows) {
      const value = String(cells[i] ?? '').trim()
      if (!value) blank++
      else if (examples.length < 2) examples.push(value.slice(0, 54))
    }
    return { rate: Math.round((1000 * blank) / props.table.rows.length) / 10, example: examples.join(' · ') }
  }),
)
const zh = {
  preview: '列样例和缺失率',
  emptyRate: '缺失',
  date: '日期列',
  amount: '金额列',
  choose: '选择列',
  unit: '单位（单一币种）',
  chart: '图形',
  line: '折线图',
  bar: '柱形图',
  refund: '计入退款（负数）',
  skip: '排除退款',
  months: '有效月份需为 1 到 12 个',
  columns: '请选择两个不同的列',
  money: '金额格式错误，最多两位小数',
  badDate: '需要有效的年月或日期',
  row: '行',
  growth: '环比',
  na: '不可计算',
  more: '查看更多',
  ask: '引用到聊天',
  report: '生成报告',
  exports: '将保存 Word、Excel 和 PNG 三份成果。原始明细不进入报告。',
  drill: '轻点图表或月份查看计入的原始行。',
  title: '月度分析',
  note: '共 {count} 行 · 空金额 {missing} 行 · 排除退款 {excluded} 行 · 未去重',
  number: '笔数',
  task: '请解读月度趋势和异常，不推测原始明细。',
}
const en = {
  preview: 'Column samples and missing values',
  emptyRate: 'Missing',
  date: 'Date column',
  amount: 'Amount column',
  choose: 'Select column',
  unit: 'Unit (one currency)',
  chart: 'Chart',
  line: 'Line',
  bar: 'Bars',
  refund: 'Include refunds (negative)',
  skip: 'Exclude refunds',
  months: 'Use 1–12 valid months',
  columns: 'Select two distinct columns',
  money: 'Invalid amount (two decimals max)',
  badDate: 'Invalid date or month',
  row: 'Row',
  growth: 'MoM',
  na: 'N/A',
  more: 'Show more',
  ask: 'Use in chat',
  report: 'Make report',
  exports: 'Saves Word, Excel and PNG without the original detail rows.',
  drill: 'Tap the chart or month to inspect included rows.',
  title: 'Monthly report',
  note: '{count} rows · {missing} empty · {excluded} refunds excluded · No deduplication',
  number: 'Count',
  task: 'Explain trends and anomalies without inferring individual records.',
}
const { t } = useI18n({ useScope: 'local', messages: { zh, 'zh-CN': zh, en } })
function index(re) {
  const cols = props.table.headers.map((v, i) => (re.test(v.trim()) ? i : -1)).filter((i) => i >= 0)
  return cols.length === 1 ? cols[0] : -1
}
const opt = reactive({
  date: index(/^(日期|月份|month|date)$/i),
  amount: index(/^(金额|amount)$/i),
  unit: 'CNY',
  refunds: true,
  line: false,
  ...props.options,
})
const canvas = ref(),
  report = shallowRef(null),
  issue = ref(''),
  panels = {},
  limits = reactive({})
watch(
  [() => props.table, () => opt.amount, () => opt.date, () => opt.refunds],
  () => {
    try {
      report.value = aggregate(props.table, opt)
      issue.value = ''
    } catch (e) {
      report.value = null
      issue.value = (e.row ? t('row') + ' ' + e.row + ' · ' : '') + t(e.message === 'date' ? 'badDate' : e.message)
    }
  },
  { immediate: true },
)
watch(
  [report, canvas, () => opt.line],
  () => {
    if (canvas.value && report.value) plot(canvas.value, report.value.data, opt.line)
  },
  { flush: 'post', immediate: true },
)
const subtitle = computed(() => [opt.unit, t(opt.refunds ? 'refund' : 'skip'), t('note', report.value)].join(' · '))
const rows = computed(() => [
  [t('date'), t('amount') + ' (' + opt.unit + ')', t('growth'), t('number')],
  ...report.value.data.map((d) => [d.month, d.value, d.change ?? t('na'), String(d.details.length)]),
])
const summary = computed(() => [t('task'), subtitle.value, ...rows.value.map((r) => r.join(' · '))].join('\n'))
function hit(e) {
  const r = canvas.value.getBoundingClientRect()
  const n = Math.round((((e.clientY - r.top) * canvas.value.height) / r.height - 80) / 64)
  const el = panels[report.value.data[n]?.month]
  if (el) {
    el.open = true
    el.scrollIntoView({ block: 'nearest' })
  }
}
async function generate() {
  await nextTick()
  const png = Uint8Array.from(atob(canvas.value.toDataURL('image/png').split(',')[1]), (ch) => ch.charCodeAt(0))
  const title = t('title') + ' · ' + t(opt.line ? 'line' : 'bar')
  await props.save(
    title + ' · ' + subtitle.value,
    { png, docx: word(title, subtitle.value, rows.value, png, canvas.value.height), xlsx: workbook(rows.value) },
    { ...opt },
  )
}
</script>
<style scoped>
canvas {
  display: block;
  width: 100%;
  border-radius: 14px;
  cursor: pointer;
  margin: 8px 0;
}
summary {
  font-size: 14px;
  cursor: pointer;
  padding: 14px 0;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
details .pair {
  padding: 6px 12px;
  font-size: 14px;
}
.toggle {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
}
</style>
