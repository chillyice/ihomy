<template>
  <div class="job">
    <div class="odds">
      <div>
        <b>{{ t('matchLevel', { skill: skillName(job.skill), you: job.trained, cell: brief.level }) }}</b>
        <small v-if="delta">{{ t('baseRate') }} {{ delta > 0 ? '+' : '−' }} {{ Math.abs(delta) }}%</small>
      </div>
      <span
        >{{ t('successRate') }} <strong :class="{ risk: delta < 0 }">{{ job.successBp / 100 }}%</strong></span
      >
    </div>
    <div class="quota">
      <div class="line">
        <b>{{ t('target') }} {{ total }} / {{ job.goal }}</b>
        <b :class="{ risk: live && remaining < job.perMs }">{{ clock }}</b>
      </div>
      <div class="track" role="progressbar" :aria-label="t('target')" :aria-valuenow="Math.min(total, job.goal)" :aria-valuemax="job.goal">
        <i :style="{ transform: 'scaleX(' + Math.min(1, total / job.goal) + ')' }" />
      </div>
    </div>
    <template v-if="live && live.nextMs">
      <div class="line">
        <b>{{ lastChance ? t('outOfTime') : t('cycleCount', { n: rounds.length + 1, max: Math.floor(job.limitMs / job.perMs) }) }}</b>
        <span>{{ t('seconds', { n: (Math.ceil(Math.max(0, live.nextMs - elapsed) / 100) / 10).toFixed(1) }) }}</span>
      </div>
      <WorkProgress
        v-if="!lastChance"
        :timer="timer"
        :label="t('cycleCount', { n: rounds.length + 1, max: Math.floor(job.limitMs / job.perMs) })"
      />
    </template>
    <div v-if="!report" class="line pace">
      <span>{{ t('pace', { s: seconds(job.perMs), n: job.efficiencyBp / 100 }) }}</span>
      <span>{{ t('yield', { n: job.minYield === job.maxYield ? job.minYield : job.minYield + '–' + job.maxYield }) }}</span>
    </div>
    <div v-if="rounds.length" class="record">
      <div class="rolls">
        <button
          type="button"
          v-for="(row, i) in rounds"
          :key="i"
          :class="{ miss: !row.success }"
          :aria-label="outcome(i)"
          :aria-pressed="i === index"
          @click="picked = i"
        >
          <small>{{ i + 1 }}</small
          >{{ row.success ? '+' + gain(i) : '×' }}
        </button>
      </div>
      <div class="chance" aria-hidden="true" :style="{ '--odds': job.successBp / 100 + '%' }">
        <i :key="rounds.length + ':' + index" :style="{ left: rounds[index].drawBp / 100 + '%' }"></i>
      </div>
      <div class="line" role="status" :class="{ risk: !rounds[index].success }">
        <span
          >{{ t('roll', { n: index + 1, roll: rounds[index].drawBp / 100 }) }} {{ rounds[index].success ? '≤' : '>' }}
          {{ job.successBp / 100 }}%</span
        >
        <b>{{ rounds[index].success ? t('hit', { n: gain(index) }) : t('miss') }}</b>
      </div>
      <small v-if="extraCopies > 0 || rounds[index].extraYield" class="breakdown">
        {{ t('baseUnits', { n: rounds[index].baseYield }) }}
        <b v-if="extraCopies > 0"> {{ t('efficiencyUnits', { n: extraCopies }) }}</b>
        <b v-if="rounds[index].extraYield"> {{ t('bonusUnits', { n: rounds[index].extraYield }) }}</b>
      </small>
    </div>
    <small v-if="report" class="summary" :class="{ risk: !report.won }">
      {{ t('tally', { n: rounds.length, hits: rounds.filter((r) => r.success).length }) }}
      <b v-if="total < job.goal"> · {{ t('shortfall', { n: job.goal - total }) }}</b>
    </small>
    <template v-if="live">
      <small v-if="live.pushed">{{ t('pushed', { s: seconds(job.perMs) }) }}</small>
      <button
        v-else-if="live.nextMs && rounds.some((r) => !r.success)"
        type="button"
        class="hs-mini push"
        :disabled="busy || life <= live.pushCost || !remaining"
        @click="$emit('push')"
      >
        {{ t('push', { s: seconds(job.perMs), n: live.pushCost }) }}
      </button>
    </template>
  </div>
</template>
<script setup>
import { computed, ref, watch, onBeforeUnmount, provide } from 'vue'
import { useI18n } from 'vue-i18n'
import WorkProgress from './WorkProgress.vue'
import { workClock, workTiming } from './workProgress'
import messages from './riverVoyageMessages'

const props = defineProps({ brief: Object, live: Object, report: Object, skillName: Function, busy: Boolean, life: Number })
defineEmits(['push'])
const { t } = useI18n({ useScope: 'local', messages })
const job = computed(() => props.brief.job)
const rounds = computed(() => props.report?.rounds || props.live?.rounds || [])
const total = computed(() => rounds.value.at(-1)?.total || 0)
const delta = computed(() => (job.value.successBp - 8000) / 100)
const picked = ref(null)
const index = computed(() => picked.value ?? rounds.value.length - 1)
const gain = (i) => rounds.value[i].total - (rounds.value[i - 1]?.total || 0)
const extraCopies = computed(() => {
  const row = rounds.value[index.value]
  return row?.baseYield ? gain(index.value) - row.baseYield - row.extraYield : 0
})
const outcome = (i) => t('working', { n: i + 1 }) + ' ' + (rounds.value[i].success ? t('hit', { n: gain(i) }) : t('miss'))
const seconds = (ms) => Number((ms / 1000).toFixed(2))
const now = ref(0)
provide(workClock, now)
const timer = ref(null)
const anchor = ref(0)
const elapsed = computed(() => (props.live ? Math.min(props.live.nextMs || job.value.limitMs, now.value - anchor.value) : 0))
const remaining = computed(() => Math.max(0, job.value.limitMs - elapsed.value))
const lastChance = computed(() => props.live?.nextMs < (rounds.value.length + 1) * job.value.perMs)
const clock = computed(() => {
  if (props.report) return total.value >= job.value.goal ? t('used', { s: seconds(rounds.value.at(-1)?.atMs || 0) }) : t('timeout')
  return props.live ? t('timeLeft', { s: Math.ceil(remaining.value / 1000) }) : t('limit', { s: seconds(job.value.limitMs) })
})
let tick
watch(
  () => props.live,
  (live) => {
    clearInterval(tick)
    picked.value = null
    if (!live) return
    now.value = performance.now()
    anchor.value = (live.receivedAt ?? now.value) - live.elapsedMs
    timer.value = workTiming(anchor.value + live.rounds.length * job.value.perMs, job.value.perMs, 0, 1)
    if (live.nextMs)
      tick = setInterval(() => {
        now.value = performance.now()
      }, 100)
  },
  { immediate: true },
)
onBeforeUnmount(() => clearInterval(tick))
</script>
<style scoped>
.job,
.quota,
.record {
  display: grid;
  min-width: 0;
  gap: 8px;
  font-variant-numeric: tabular-nums;
}
.line,
.odds,
.rolls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 4px 8px;
}
.odds,
.record {
  background: var(--hs-paper);
  box-shadow: var(--hs-inset);
  padding: 8px 10px;
  border-radius: 8px;
}
.odds strong {
  font-size: 19px;
  color: var(--color-brand);
}
.odds small {
  display: block;
}
small,
.pace {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.track {
  height: 12px;
  border-radius: 8px;
  overflow: hidden;
  background: var(--hs-line);
  box-shadow: var(--hs-inset);
}
.track i {
  display: block;
  height: 100%;
  background: var(--color-brand);
  transform-origin: left;
  transition: transform 300ms ease-out;
}
.job :deep(.work-progress) {
  height: 8px;
  background: var(--hs-line);
}
.job :deep(.hs-progress-fill) {
  display: block;
  height: 100%;
  background: var(--hs-wood-ink);
}
.chance {
  --odds: 80%;
  height: 6px;
  position: relative;
  margin: 4px 5px;
  border-radius: 6px;
  background: linear-gradient(to right, var(--color-income) var(--odds), var(--color-expense) var(--odds));
}
.chance i {
  position: absolute;
  top: 50%;
  width: 12px;
  height: 12px;
  box-sizing: border-box;
  transform: translate(-50%, -50%) rotate(45deg);
  border-radius: 2px;
  border: 2px solid var(--color-card);
  background: var(--color-text);
  box-shadow: 0 0 0 1px var(--hs-line);
}
.breakdown b {
  margin-inline-start: 0.6em;
  color: var(--color-brand);
}
@media (prefers-reduced-motion: no-preference) {
  .chance i {
    animation: land 320ms ease-out;
  }
  @keyframes land {
    from {
      transform: translate(-50%, -125%) rotate(45deg) scale(1.65);
    }
  }
}
.rolls {
  justify-content: flex-start;
  gap: 5px;
}
.rolls button {
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  color: var(--color-brand);
  background: var(--color-card);
  display: flex;
  gap: 4px;
  align-items: baseline;
  font-weight: 700;
  font-size: 14px;
  font-family: inherit;
  padding: 4px 7px;
  cursor: pointer;
}
.rolls button[aria-pressed='true'] {
  border-color: currentColor;
  box-shadow: 0 0 0 1px currentColor;
}
.rolls button.miss,
.odds .risk,
.risk {
  color: var(--color-expense);
}
.rolls small {
  font-weight: 400;
  font-size: 11px;
}
.record .line:not(.risk) b {
  color: var(--color-brand);
}
@media (prefers-reduced-motion: reduce) {
  .track i {
    transition: none;
  }
}
</style>
