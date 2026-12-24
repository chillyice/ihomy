<template>
  <aside v-if="mode" class="order-sheet" :aria-label="t('work')">
    <header>
      <template v-if="row">
        <button type="button" class="back" :aria-label="t('back')" @click="backToList">‹</button>
        <h2><MaterialIcon :code="row.outputs[0]?.item" /> {{ row.name }}</h2>
        <small>Lv.{{ row.level }}</small>
      </template>
      <span v-else>{{ mode === 'pick' ? title : t('ledger') }}</span
      ><button type="button" class="dismiss" :aria-label="t('hide')" @click="emit('hide')">×</button>
    </header>
    <template v-if="mode === 'pick'">
      <template v-if="!row">
        <div v-if="rows.length > 6" class="filter">
          <input type="search" v-model.trim="query" :placeholder="t('find')" :aria-label="t('find')" /><label
            ><input type="checkbox" v-model="ready" />{{ t('ready') }}</label
          >
        </div>
        <div ref="catalog" class="catalog order-scroll">
          <button v-for="r in choices" :key="r.code" :data-state="r.state" @click="select(r)">
            <MaterialIcon :code="r.outputs[0]?.item" />
            <span
              >{{ r.name
              }}<small>{{
                r.state === 'READY' ? t('ready') : r.state === 'LOCKED' ? t('requiresLevel', { n: r.level }) : r.tagText
              }}</small></span
            >
          </button>
        </div>
        <p v-if="!choices.length">{{ t('empty') }}</p>
      </template>
      <template v-else>
        <div class="order-scroll">
          <div class="line fine">
            <span>{{ t('cycle') }} · {{ duration(preview?.perMs || row.perMs) }}</span
            ><span>{{ t('xp') }} +{{ row.xp }}</span>
          </div>
          <section v-if="row.inputs.length">
            <div class="line fine">
              <b>{{ t('materials') }}</b
              ><span>{{ t(count ? 'stock' : 'unitStock') }}</span>
            </div>
            <button v-for="need in row.inputs" :key="need.item" class="line material" @click="emit('inspect', need.item)">
              <span><MaterialIcon :code="need.item" /> {{ need.name || need.item }} × {{ need.qty }}</span>
              <b :class="{ short: need.have < need.qty * estimateCount }">{{ need.have }} / {{ need.qty * estimateCount }} ›</b>
            </button>
          </section>
          <section>
            <b class="fine">{{ row.zone || row.gatherAll ? t('possible') : t('output') }}</b>
            <div class="line" v-for="out in row.outputs" :key="out.item">
              <span><MaterialIcon :code="out.item" /> {{ out.name }}</span
              ><b>× {{ quantity(out) }}</b>
            </div>
          </section>
          <div class="line counter">
            <span>{{ t('runs') }}</span
            ><button :disabled="!count" @click="count = count > 1 ? count - 1 : 0">−</button>
            <input
              type="number"
              min="1"
              max="9999"
              step="1"
              :aria-label="t('runs')"
              placeholder="∞"
              :title="t('endless')"
              :value="count || ''"
              @input="setCount($event.target)"
            />
            <button :disabled="count >= 9999" @click="count++">＋</button>
            <button :disabled="!cap" @click="count = plan ? cap : 10">{{ plan ? t('max', { n: cap }) : t('ten') }}</button>
          </div>
          <p v-if="(row.tagText || count > cap) && !admission.check" class="short">{{ row.tagText || t('notEnough') }}</p>
          <p v-if="!count" class="fine">{{ t('endless') }}</p>
          <div class="estimate">
            <div class="line">
              <span>{{ t(count ? 'estimate' : 'cycle') }} · {{ duration(estimate.estimatedMs) }}</span
              ><b>{{ t('xp') }} +{{ row.xp * estimateCount }}</b>
            </div>
            <div v-for="o in estimate.outputs" :key="o.item">{{ o.name }} × {{ quantity(o) }}</div>
          </div>
        </div>
        <div class="order-actions">
          <button class="primary" :disabled="busy || row.state !== 'READY' || estimateCount > cap" @click="submit(start)">
            {{ t('start') }}
          </button>
          <button :disabled="busy || full || !admission.allowed" @click="submit(enqueue)">{{ full ? t('full') : t('add') }}</button>
        </div>
      </template>
    </template>
    <template v-else>
      <h2>{{ activity?.name || t('settled') }}</h2>
      <template v-if="activity">
        <div class="line">
          <span>{{ activity.paused ? t('paused') : runs }}</span
          ><b v-if="head?.times">{{ head.done }} / {{ head.times }}</b>
        </div>
        <WorkProgress v-if="timer" :timer="timer" :label="activity.name" />
        <div v-if="left" class="line fine">
          <span>{{ t('thisRound') }} {{ duration(left.cycle) }}</span
          ><span v-if="left.total != null">{{ t('remaining') }} {{ duration(left.total) }}</span>
        </div>
        <p v-if="queue.length > 1">{{ t('queued', { n: queue.length - 1 }) }} · {{ queue[1].name }}</p>
      </template>
      <section>
        <b class="fine">{{ t('received') }}</b>
        <p v-if="!totals.length && !Object.keys(xp).length">{{ t('waiting') }}</p>
        <div class="line" v-for="o in totals" :key="o.code">
          <span><MaterialIcon :code="o.code" /> {{ o.name }}</span
          ><b>+{{ o.qty }}</b>
        </div>
        <div v-for="(value, key) in xp" :key="key" class="line">
          <span>{{ skillName(key) }} · {{ t('xp') }}</span
          ><b>+{{ value }}</b>
        </div>
      </section>
      <div class="line">
        <button v-if="rows.length" @click="emit('pick')">{{ t('choose') }}</button
        ><button v-if="activity" :disabled="busy" @click="stop">{{ t('stop') }}</button>
      </div>
      <button v-if="activity" class="link" @click="emit('details')">{{ t('queue') }} ›</button>
      <button class="primary" @click="emit('hide')">{{ t('hide') }}</button>
    </template>
  </aside>
  <template v-else-if="onSite">
    <button class="order-dock" @click="emit('progress')">
      <div class="line">
        <strong>{{ activity?.name || t('settled') }}</strong
        ><span>{{ activity?.paused ? t('paused') : runs }} ›</span>
      </div>
      <WorkProgress v-if="timer" :timer="timer" :label="activity?.name || t('work')" />
      <div class="line">
        <small>{{ summary || t('waiting') }}</small
        ><small v-if="left">{{ t('thisRound') }} {{ duration(left.cycle) }}</small>
      </div>
    </button>
  </template>
</template>
<script setup>
import { computed, inject, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { batchEstimate, queueAdmission } from '@/utils/games/homesteadPlan'
import { workClock } from './workProgress'
import { timeLeft, quantity, capFor, remainingRuns } from './sceneWork'
import WorkProgress from './WorkProgress.vue'
import MaterialIcon from './MaterialIcon.vue'
import { orderMessages } from './orderMessages'
const { t } = useI18n({ useScope: 'local', messages: orderMessages })
const props = defineProps({
  mode: String,
  onSite: Boolean,
  rows: Array,
  title: String,
  activity: Object,
  timer: Object,

  totals: Array,
  xp: Object,
  queue: Array,
  full: Boolean,
  busy: Boolean,
  planWork: Function,
  duration: Function,
  skillName: Function,
  start: Function,
  enqueue: Function,
  stop: Function,
  snapshot: Number,
})
const emit = defineEmits(['pick', 'hide', 'progress', 'details', 'inspect'])
const tick = inject(workClock, ref(0))
const left = computed(() => timeLeft(props.timer, tick.value))
const summary = computed(() =>
  [
    ...props.totals.map((g) => g.name + ' +' + g.qty),
    ...Object.entries(props.xp).map(([k, v]) => props.skillName(k) + ' ' + t('xp') + ' +' + v),
  ].join('　'),
)
const head = computed(() => props.queue[0])
const runs = computed(() => (props.activity ? remainingRuns(head.value, t) : ''))

const query = ref(''),
  ready = ref(false),
  selected = ref(''),
  count = ref(0),
  preview = ref(null)
const choices = computed(() =>
  props.rows.filter(
    (r) =>
      (!ready.value || r.state === 'READY') &&
      [r.name, ...r.outputs.map((o) => o.name)].some((v) => v?.toLowerCase().includes(query.value.toLowerCase())),
  ),
)
const row = computed(() => selected.value && props.rows.find((r) => r.code === selected.value))
const estimateCount = computed(() => count.value || 1)
const plan = computed(() => (row.value?.inputs.length ? props.planWork(row.value.code, estimateCount.value) : null))
const cap = computed(() => capFor(plan.value))
const admission = computed(() => queueAdmission(row.value?.state, count.value, plan.value?.atTail))
const estimate = computed(() => batchEstimate(row.value, estimateCount.value, preview.value))
function setCount(input) {
  count.value = input.value === '' ? 0 : Math.max(1, Math.min(9999, Math.trunc(Number(input.value)) || 1))
  input.value = count.value || ''
}
const catalog = ref(null)
let scrollTop = 0
async function backToList() {
  selected.value = ''
  await nextTick()
  if (catalog.value) catalog.value.scrollTop = scrollTop
}
function select(r) {
  scrollTop = catalog.value.scrollTop
  selected.value = r.code
  count.value = 0
}
watch(
  [() => props.mode === 'pick' && row.value?.code, () => props.snapshot],
  async ([code], old, cleanup) => {
    if (old?.[0] !== code) preview.value = null
    if (!code) return
    let valid = true
    cleanup(() => {
      valid = false
    })
    try {
      const res = await homesteadApi.actionPreview(code, null)
      if (valid) preview.value = res
    } catch {
      if (valid) preview.value = null
    }
  },
  { immediate: true },
)
async function submit(send) {
  if (props.busy || !row.value) return
  const code = row.value.code
  const result = await send(code, count.value, null)
  if (result && props.mode === 'pick' && row.value?.code === code) emit('progress')
}
</script>
<style scoped src="./sceneWork.css"></style>
