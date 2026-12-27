<template>
  <aside v-if="mode" class="order-sheet" :aria-label="t('work')">
    <header>
      <span>{{ t('ledger') }}</span
      ><button type="button" class="dismiss" data-panel-close :aria-label="t('hide')" @click="emit('hide')">×</button>
    </header>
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
      <button v-if="canPlay" @click="emit('pick')">{{ t('choose') }}</button
      ><button v-if="activity" :disabled="busy" @click="stop">{{ t('stop') }}</button>
    </div>
    <button v-if="activity" class="link" @click="emit('details')">{{ t('queue') }} ›</button>
    <button class="primary" @click="emit('hide')">{{ t('hide') }}</button>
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
import { computed, inject, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { workClock } from './workProgress'
import { timeLeft, remainingRuns } from './sceneWork'
import WorkProgress from './WorkProgress.vue'
import MaterialIcon from './MaterialIcon.vue'
import { orderMessages } from './orderMessages'
const { t } = useI18n({ useScope: 'local', messages: orderMessages })
const props = defineProps({
  mode: String,
  onSite: Boolean,
  canPlay: Boolean,
  activity: Object,
  timer: Object,

  totals: Array,
  xp: Object,
  queue: Array,
  busy: Boolean,
  duration: Function,
  skillName: Function,
  stop: Function,
})
const emit = defineEmits(['pick', 'hide', 'progress', 'details'])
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
</script>
<style scoped src="./sceneWork.css"></style>
