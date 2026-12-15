<template>
  <section class="village">
    <header class="idle-title">
      <h2>{{ $t('games.homestead.village.map') }}</h2>
      <span class="idle-status" :class="{ 'is-running': activity && !activity.paused }">{{ status }}</span>
    </header>
    <slot name="guide" />

    <div v-if="!activity && choices.length" class="idle-skills" role="group" :aria-label="$t('games.homestead.village.choose')">
      <button v-for="row in choices" :key="row.skill" type="button" aria-haspopup="dialog" @click="$emit('prepare', row)">
        <img v-if="skillArt[row.skill]" class="idle-art" :src="skillArt[row.skill]" alt="" width="112" height="112" />
        <el-icon v-else class="idle-fallback" aria-hidden="true"><Timer /></el-icon>
        <span class="idle-caption">
          <strong>{{ row.name }}</strong>
          <small>{{ skillName(row.skill) }}</small>
        </span>
      </button>
    </div>

    <button v-else-if="!activity" type="button" class="hearth-primary" @click="$emit('select', 'WORK')">
      {{ $t('games.homestead.village.choose') }}
    </button>

    <article v-if="activity" class="idle-work" @click="$emit('enter')" v-a11y-click>
      <header class="hearth-job">
        <WorkIllustration v-if="skillArt[activity.skill]" class="idle-art" :skill="activity.skill" :paused="activity.paused || paused" />
        <el-icon v-else class="idle-fallback" aria-hidden="true"><Timer /></el-icon>
        <h3>{{ activity.name }}</h3>
        <button type="button" class="hearth-primary" :disabled="busy" @click.stop="$emit('stop')">
          <el-icon aria-hidden="true"><VideoPause /></el-icon>{{ $t('games.homestead.stop') }}
        </button>
      </header>

      <p class="idle-meta">
        <span>{{ $t('games.homestead.village.cost', { n: activity.per }) }}</span>
        <span v-if="activity.loadoutName" class="idle-loadout">
          {{ $t('games.homestead.gear.loadouts') }} · {{ activity.loadoutName }}
        </span>
      </p>

      <div
        class="hearth-progress"
        role="progressbar"
        :aria-label="$t('games.homestead.village.progress')"
        :aria-valuenow="percent"
        aria-valuemin="0"
        aria-valuemax="100"
      >
        <i :key="barKey" class="hearth-progress-fill" :class="{ 'is-paused': paused }" :style="fillStyle" />
      </div>
    </article>

    <article v-if="queueRows.length" class="idle-queue">
      <h3>{{ $t('games.homestead.queue.workTitle', { n: queueRows.length }) }}</h3>
      <ol class="idle-queue-list">
        <li v-for="(item, index) in queueRows" :key="item.index ?? index">
          <span class="idle-queue-order" aria-hidden="true">{{ index + 1 }}</span>
          <b class="idle-queue-name">{{ item.name }}</b>
          <small v-if="item.loadoutName" class="idle-queue-loadout">
            {{ $t('games.homestead.gear.loadouts') }} · {{ item.loadoutName }}
          </small>
          <em class="idle-queue-meta">{{ queueText(item) }}</em>
        </li>
      </ol>
    </article>

    <footer class="village-foot">
      <nav :aria-label="$t('games.homestead.workshop.yard')">
        <button type="button" @click="$emit('select', 'BAG')">
          <el-icon aria-hidden="true"><Handbag /></el-icon>{{ $t('games.homestead.tabBag') }}
        </button>
        <button type="button" @click="$emit('enter')">
          {{ $t('games.homestead.village.enter') }}<el-icon aria-hidden="true"><ArrowRight /></el-icon>
        </button>
      </nav>
    </footer>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowRight, Handbag, Timer, VideoPause } from '@element-plus/icons-vue'
import WorkIllustration from './WorkIllustration.vue'
import { skillArt } from './skillArt.js'

const props = defineProps({
  choices: { type: Array, required: true },
  skillName: { type: Function, required: true },
  activity: Object,
  busy: Boolean,
  /** 当前这一件的单件时长(毫秒):进度条按这个时长循环走,不做每秒重绘 */
  unitMs: Number,
  /** 这一件已经走了多久(毫秒),用负 animation-delay 把动画对齐到这里的相位 */
  elapsedMs: Number,
  /** 材料断了:动画就地停住,等补齐材料由服务端快照重新对账 */
  paused: Boolean,
  /** 每次快照同步换一次:让进度条按新相位重新起跑(平时不重挂,保持连续) */
  syncStamp: Number,
  /** 排在工作位后面等待的队列项(队头就是上面那张「当前工作」卡) */
  queueRows: { type: Array, default: () => [] },
})
defineEmits(['prepare', 'stop', 'select', 'enter'])
const { t } = useI18n()
const status = computed(() => {
  if (props.activity) return t(props.activity.paused ? 'games.homestead.actionLack' : 'games.homestead.current')
  return t(props.choices.some((row) => row.state === 'READY') ? 'games.homestead.village.ready' : 'games.homestead.idle')
})
const unit = computed(() => Math.max(0, Number(props.unitMs) || 0))
const elapsed = computed(() => (props.paused ? 0 : Math.max(0, Number(props.elapsedMs) || 0)))
const percent = computed(() => (unit.value > 0 ? Math.min(100, Math.round((elapsed.value / unit.value) * 100)) : 0))
/** 快照同步/换活/单件时长变了才重挂元素,平时让 CSS 动画自己连续走 */
const barKey = computed(() => `${props.syncStamp}:${props.activity?.skill || ''}:${props.activity?.name || ''}:${unit.value}`)
// 相位只在重新对账的那一刻取一次:动画自己往前跑,别每秒改 animation-delay(会让进度条跳一下)
const phaseMs = ref(0)
watch(
  barKey,
  () => {
    phaseMs.value = elapsed.value
  },
  { immediate: true, flush: 'sync' },
)
const fillStyle = computed(() => ({
  animationDuration: Math.max(1, unit.value) + 'ms',
  animationDelay: '-' + phaseMs.value + 'ms',
}))
/** 队列项的进度文案:战斗按场、服务按件、挂机动作按次;不限次数显示「一直做」 */
function queueText(item) {
  if (!item?.times) return t('games.homestead.queue.endless')
  const key = item.battle ? 'battleProgress' : item.service ? 'serviceProgress' : 'progress'
  return t('games.homestead.queue.' + key, { done: item.done || 0, n: item.times })
}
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
.village-foot,
.village-foot nav,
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
  gap: 6px;
  padding: 4px 7px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
  font-size: 14px;
}
.idle-caption {
  display: grid;
  gap: 2px;
  text-align: start;
  overflow-wrap: anywhere;
}
.idle-caption small {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.idle-art,
.village .idle-fallback {
  display: block;
  flex: none;
  width: clamp(44px, 8cqw, 54px);
  height: clamp(44px, 8cqw, 54px);
  object-fit: contain;
}
.village .idle-fallback {
  display: grid;
  place-items: center;
  font-size: 24px;
  color: var(--color-text-secondary);
}
.idle-work {
  padding: clamp(14px, 3.4cqw, 28px);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-card);
  cursor: pointer;
}
.idle-work:focus-visible {
  outline: 2px solid var(--gs-accent);
  outline-offset: -3px;
}
.hearth-job {
  gap: 10px;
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
  background: var(--color-brand);
  color: var(--color-brand-text);
  font-weight: 700;
}
.idle-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin: 12px 0 14px;
  color: var(--color-text-secondary);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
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
  animation-name: hs-village-fill;
  animation-timing-function: linear;
  animation-iteration-count: infinite;
  animation-fill-mode: both;
}
.hearth-progress i.is-paused {
  animation-play-state: paused;
}
@keyframes hs-village-fill {
  from {
    transform: scaleX(0);
  }
  to {
    transform: scaleX(1);
  }
}
/* 队列里等待中的工作:当前工作卡下面只列「接下来」几件 */
.idle-queue {
  margin-top: 12px;
  padding: clamp(10px, 2.4cqw, 18px) clamp(12px, 3cqw, 22px);
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-card);
}
.idle-queue h3 {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-secondary);
}
.idle-queue-list {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}
.idle-queue-list li {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  font-size: clamp(13px, 2.4cqw, 15px);
}
.idle-queue-order {
  flex: none;
  display: grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--color-border);
  color: var(--color-text-secondary);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  align-self: center;
}
.idle-queue-name {
  font-weight: 600;
  overflow-wrap: anywhere;
}
.idle-queue-loadout {
  flex: none;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.idle-queue-meta {
  flex: none;
  margin-inline-start: auto;
  font-style: normal;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.village-foot {
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 0 8px;
  margin-top: 5px;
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
  .village .hearth-primary:hover:enabled {
    background: var(--color-brand-hover);
  }
  .idle-skills button:hover {
    border-color: var(--gs-accent);
  }
  .village-foot button:hover {
    text-decoration: underline;
  }
}
@container (max-width: 540px) {
  .idle-title {
    margin-bottom: 10px;
  }
  .idle-skills button {
    flex-direction: column;
    gap: 2px;
    padding: 4px 2px 6px;
    font-size: 12px;
  }
  .idle-caption {
    text-align: center;
  }
  .hearth-job {
    gap: 6px;
  }
  .village .hearth-primary {
    padding-inline: 9px;
  }
}
</style>
