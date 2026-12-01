<template>
  <section class="village">
    <header class="idle-title">
      <h2>{{ $t('games.homestead.village.map') }}</h2>
      <span class="idle-status" :class="{ 'is-running': activity && !activity.paused }">{{ status }}</span>
    </header>

    <div v-if="!activity && choices.length" class="idle-skills" role="group" :aria-label="$t('games.homestead.village.choose')">
      <button
        v-for="row in choices"
        :key="row.skill"
        type="button"
        :aria-pressed="choice?.skill === row.skill"
        @click="selected = row.skill"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="icons[row.skill]" /></svg>
        {{ skillName(row.skill) }}
      </button>
    </div>

    <article class="idle-work">
      <header class="hearth-job">
        <span class="idle-icon" aria-hidden="true">
          <svg v-if="icons[skill]" viewBox="0 0 24 24"><path :d="icons[skill]" /></svg>
          <el-icon v-else><Timer /></el-icon>
        </span>
        <h3>{{ activity?.name || choice?.name || $t('games.homestead.idle') }}</h3>
        <button v-if="activity" type="button" class="hearth-primary" :disabled="busy" @click="$emit('stop')">
          <el-icon aria-hidden="true"><VideoPause /></el-icon>{{ $t('games.homestead.stop') }}
        </button>
        <button
          v-else-if="choice"
          type="button"
          class="hearth-primary"
          :disabled="busy || choice.state !== 'READY'"
          @click="$emit('start', choice.code)"
        >
          <el-icon aria-hidden="true"><VideoPlay /></el-icon>{{ $t('games.homestead.start') }}
        </button>
        <button v-else type="button" class="hearth-primary" @click="$emit('select', 'WORK')">
          {{ $t('games.homestead.village.choose') }}
        </button>
      </header>

      <dl v-if="activity || choice" class="hearth-detail">
        <div>
          <dt>{{ $t('games.homestead.village.cycle') }}</dt>
          <dd>{{ $t('games.homestead.village.seconds', { n: activity?.per ?? choice?.per }) }}</dd>
        </div>
        <div v-if="output">
          <dt>{{ $t('games.homestead.village.output') }}</dt>
          <dd>{{ output }}</dd>
        </div>
        <div v-if="stock != null">
          <dt>{{ $t('games.homestead.village.stock') }}</dt>
          <dd>{{ stock.toLocaleString($i18n.locale) }}</dd>
        </div>
      </dl>

      <div v-if="activity && !activity.paused" class="idle-cycle">
        <div class="idle-clock">
          <span
            >{{ $t('games.homestead.village.progress') }} <b>{{ percent }}%</b></span
          >
          <span>{{ $t('games.homestead.remaining', { s: secondsLeft }) }}</span>
        </div>
        <div
          class="hearth-progress"
          role="progressbar"
          :aria-label="$t('games.homestead.village.progress')"
          :aria-valuenow="percent"
          aria-valuemin="0"
          aria-valuemax="100"
        >
          <i :style="{ transform: 'scaleX(' + ratio + ')' }" />
        </div>
      </div>
      <p v-else-if="activity?.paused" class="idle-note">{{ $t('games.homestead.materialsAuto') }}</p>
      <p v-else-if="choice && choice.state !== 'READY'" class="idle-note">
        {{ choice.tagText }}<template v-if="choice.missingText"> · {{ choice.missingText }}</template>
      </p>
    </article>

    <footer class="village-foot">
      <p>
        <el-icon aria-hidden="true"><Clock /></el-icon>{{ $t('games.homestead.village.offline') }}
      </p>
      <nav :aria-label="$t('games.homestead.workshop.yard')">
        <button type="button" @click="$emit('select', 'BAG')">
          <el-icon aria-hidden="true"><Handbag /></el-icon>{{ $t('games.homestead.tabBag') }}
        </button>
        <button type="button" @click="$emit('select', 'YARD')">
          {{ $t('games.homestead.village.more') }}<el-icon aria-hidden="true"><ArrowRight /></el-icon>
        </button>
      </nav>
    </footer>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight, Clock, Handbag, Timer, VideoPause, VideoPlay } from '@element-plus/icons-vue'

const props = defineProps({
  choices: { type: Array, required: true },
  inventory: { type: Object, required: true },
  skillName: { type: Function, required: true },
  activity: Object,
  busy: Boolean,
  progressRatio: Number,
  secondsLeft: Number,
})
defineEmits(['start', 'stop', 'select'])
const { t } = useI18n()
const icons = {
  WOOD: 'M4 20 15 9l2 2L6 22z M10 5l3-3 3 3 3 1 3 4-5 4-3-4-1-3z',
  FISHING: 'M3 12c3-4.5 6-6 9-5s5 3 6 5c-1 2-3 4-6 5s-6-.5-9-5z M18 12l4-4v8z M8 10.5h.1',
  COOKING: 'M3 12h18c-.6 5-4 8-9 8s-8.4-3-9-8z M2 12h2m17 0h1 M7 9c-2-2 2-3 0-5m5 5c-2-2 2-3 0-5m5 5c-2-2 2-3 0-5',
  FARM: 'M12 21v-9 M12 14C6 14 3 10 3 6c5 0 9 2 9 8z M12 12c0-6 4-9 9-9 0 5-3 9-9 9z M5 21c4-2 10-2 14 0',
}
const selected = ref('')
const choice = computed(
  () => props.choices.find((row) => row.skill === selected.value) || props.choices.find((row) => row.state === 'READY') || props.choices[0],
)
const skill = computed(() => (props.activity ? props.activity.skill : choice.value?.skill))
const status = computed(() => {
  if (props.activity) return t(props.activity.paused ? 'games.homestead.actionLack' : 'games.homestead.current')
  return t(choice.value?.state === 'READY' ? 'games.homestead.village.ready' : 'games.homestead.idle')
})
const output = computed(() => (props.activity ? props.activity.yield : choice.value?.outputsText))
const stock = computed(() => {
  if (props.activity) return props.activity.stock
  const outputs = choice.value?.outputs
  return outputs?.length === 1 ? props.inventory[outputs[0].item] || 0 : null
})
const ratio = computed(() => Math.max(0, Math.min(1, Number(props.progressRatio) || 0)))
const percent = computed(() => Math.round(ratio.value * 100))
</script>

<style scoped>
.village {
  flex: none;
  width: min(100%, 800px);
  margin: clamp(0px, 2cqh, 20px) auto 0;
  padding: clamp(6px, 2cqw, 20px);
  box-sizing: border-box;
  container-type: inline-size;
  color: var(--color-text);
}
.village button {
  font: inherit;
  color: inherit;
  cursor: pointer;
}
.village button:focus-visible {
  outline: 2px solid var(--gs-accent);
  outline-offset: -3px;
}
.village button:disabled {
  opacity: 0.55;
  cursor: default;
}
.idle-title,
.hearth-job,
.idle-clock,
.village-foot,
.village-foot nav,
.village-foot p,
.village-foot button,
.hearth-primary {
  display: flex;
  align-items: center;
}
.idle-title {
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}
.idle-title h2,
.hearth-job h3 {
  margin: 0;
  line-height: 1.25;
}
.idle-title h2 {
  font-size: clamp(20px, 3cqw, 27px);
}
.idle-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.idle-status::before {
  content: '';
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
}
.idle-status.is-running {
  color: var(--color-green);
}
.idle-skills {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
  margin-bottom: 12px;
}
.idle-skills button {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 7px;
  padding: 8px 4px;
  min-height: 48px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
  font-size: 14px;
}
.idle-skills button[aria-pressed='true'] {
  border-color: var(--gs-accent);
  box-shadow: inset 0 -2px var(--gs-accent);
  font-weight: 750;
  background: color-mix(in srgb, var(--gs-accent) 9%, var(--color-card));
}
.village svg:not(.el-icon svg) {
  width: 23px;
  height: 23px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.7;
  stroke-linecap: round;
  stroke-linejoin: round;
}
.idle-work {
  padding: clamp(14px, 3.4cqw, 28px);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-card);
}
.hearth-job {
  gap: 10px;
}
.idle-icon {
  display: grid;
  flex: none;
  place-items: center;
  width: 39px;
  height: 39px;
  border-radius: 10px;
  color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 12%, var(--color-card));
}
.hearth-job h3 {
  font-size: clamp(18px, 3.2cqw, 26px);
  overflow-wrap: anywhere;
}
.village .hearth-primary {
  flex: none;
  justify-content: center;
  gap: 5px;
  min-height: 44px;
  margin-inline-start: auto;
  padding: 6px 16px;
  border: 0;
  border-radius: 9px;
  background: var(--color-text);
  color: var(--color-card);
  font-weight: 700;
}
.hearth-detail {
  display: grid;
  grid-auto-columns: minmax(0, 1fr);
  grid-auto-flow: column;
  padding-top: 16px;
  margin: 16px 0 0;
  border-top: 1px solid var(--color-border);
}
.hearth-detail div + div {
  border-inline-start: 1px solid var(--color-border);
  padding-inline-start: clamp(7px, 3cqw, 24px);
}
.hearth-detail dt,
.idle-clock,
.village-foot p {
  color: var(--color-text-secondary);
  font-size: 13px;
}
.hearth-detail dd {
  margin: 4px 4px 0 0;
  font-size: clamp(15px, 2.8cqw, 23px);
  font-weight: 650;
  line-height: 1.3;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
.idle-cycle {
  margin-top: 19px;
}
.idle-clock {
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
  font-variant-numeric: tabular-nums;
}
.idle-clock b {
  color: var(--color-text);
}
.hearth-progress {
  height: 7px;
  background: var(--color-border);
  overflow: hidden;
  border-radius: 4px;
}
.hearth-progress i {
  display: block;
  height: 100%;
  background: var(--gs-accent);
  transform-origin: left center;
}
.idle-note {
  margin: 12px 0 0;
  color: var(--color-text-secondary);
  font-size: 13px;
}
.village-foot {
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 0 8px;
  margin-top: 5px;
}
.village-foot p {
  margin: 0;
  min-height: 32px;
  gap: 5px;
}
.village-foot nav {
  gap: 9px;
}
.village-foot button {
  min-height: 40px;
  padding: 3px;
  border: 0;
  background: transparent;
  gap: 5px;
  font-size: 13px;
}
@media (hover: hover) {
  .idle-skills button:hover {
    border-color: var(--gs-accent);
  }
  .village-foot button:hover {
    text-decoration: underline;
  }
}
@container (max-width: 440px) {
  .idle-title {
    margin-bottom: 10px;
  }
  .idle-skills button {
    flex-direction: column;
    gap: 3px;
    font-size: 12px;
  }
  .hearth-job {
    gap: 6px;
  }
  .village .hearth-primary {
    padding-inline: 9px;
  }
}
</style>
