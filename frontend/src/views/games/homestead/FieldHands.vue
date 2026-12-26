<template>
  <section class="field-hands" :data-field="skill" :aria-label="item" @pointerdown.stop>
    <div class="space">
      <div class="layout">
        <div class="cue" role="status">
          <FieldSprig v-if="sample != null" :kind="sample" class="sample" />
          <div class="instruction">
            <strong :class="{ warning: warning }">{{ instruction }}</strong>
            <div v-if="skill === 'STONE' && !state.done" class="gauge" aria-hidden="true">
              <i :class="{ charging: holding }" :style="{ animationDuration: chargeMs + 'ms' }" />
            </div>
          </div>
          <b v-if="count">{{ count }}</b>
        </div>
        <div ref="board" class="board">
          <FieldDrawing :state="state" :targets="targets" :holding="holding" :hit="hit" />
          <button
            v-for="spot of targets"
            :key="spot.id"
            type="button"
            class="spot"
            :disabled="!active"
            :data-spot="spot.id"
            :aria-label="label(spot.id)"
            :style="{ left: spot.at[0] / 5.4 + '%', top: spot.at[1] / 3.2 + '%' }"
            @pointerdown="press($event, spot.id)"
            @pointerup="release"
            @pointercancel="cancel"
            @contextmenu.prevent
            @click="clickSpot($event, spot.id)"
          />
        </div>
      </div>
    </div>
  </section>
</template>
<script setup>
import { computed, ref, nextTick, onMounted, onUnmounted, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import FieldDrawing from './FieldDrawing.vue'
import FieldSprig from './FieldSprig.vue'
import { createField, fieldTargets, takeStep, farmJob, gateSeconds, chargeMs, pickForce } from './fieldHands'
import { fieldHandsMessages } from './fieldHandsMessages'

const props = defineProps({ skill: String, tier: Number, round: Number, item: String, active: Boolean })
const emit = defineEmits(['complete'])
const { t } = useI18n({ useScope: 'local', messages: fieldHandsMessages })
const board = ref(null)
const state = ref(createField(props.skill, props.tier, props.round))
const targets = computed(() => fieldTargets(state.value))
const hit = ref(null),
  holding = ref(false)
const warning = ref('')
const herbIndex = (kind) => kind + (props.tier >= 7 ? 3 : 0)
const plantName = (kind) => t('plants[' + kind + ']')
const sample = computed(() => (props.skill === 'FORAGE' && !state.value.done ? herbIndex(state.value.order[state.value.step]) : null))
const count = computed(() => {
  const s = state.value
  if (s.skill === 'RANCH' || s.done) return ''
  return s.skill === 'FARM' ? (s.step % 3) + ' / 3' : s.step + ' / 4'
})
const instruction = computed(() => {
  const s = state.value
  if (s.done) return t('finish.' + s.skill)
  if (warning.value) return t(warning.value)
  if (s.skill === 'FORAGE') return t('forage', { plant: plantName(sample.value) })
  if (s.skill === 'STONE') return t(holding.value ? 'charging' : 'stone')
  if (s.skill === 'RANCH') return t('ranch')
  return t(holding.value ? 'watering' : farmJob(s))
})
const directions = { 1: 'east', '-1': 'west', 5: 'south', '-5': 'north' }
function label(id) {
  const s = state.value
  if (s.skill === 'FORAGE') return plantName(herbIndex(s.kinds[id]))
  if (s.skill === 'STONE') return t('mine')
  if (s.skill === 'RANCH') return t('guide', { dir: t(directions[id - s.position]), animal: t('animals[' + (s.tier - 1) + ']') })
  return id === 3 ? t('gate') : t(farmJob(s)) + ' · ' + t('plot', { n: id + 1 })
}

let start,
  pointer,
  turn = 0,
  waterTimer,
  feedbackTimer,
  warningTimer,
  completeTimer
function cancel() {
  holding.value = false
  pointer = null
  clearInterval(waterTimer)
}
function warn(key) {
  clearTimeout(warningTimer)
  warning.value = key
  if (key) warningTimer = setTimeout(() => (warning.value = ''), 1250)
}
function act(id, force = 0) {
  if (!props.active || state.value.done) return
  const hadFocus = board.value?.contains(document.activeElement)
  const feedback = takeStep(state.value, id, force)
  if (!feedback) return
  warn(['weak', 'hard', 'mismatch'].includes(feedback) ? feedback : '')
  hit.value = { id, turn: ++turn, feedback }
  clearTimeout(feedbackTimer)
  feedbackTimer = setTimeout(() => (hit.value = null), 360)
  if (state.value.done) {
    cancel()
    completeTimer = setTimeout(() => {
      completeTimer = null
      if (props.active) emit('complete')
    }, 450)
  } else if (hadFocus) {
    nextTick(() => {
      if (document.activeElement === document.body) board.value?.querySelector('button')?.focus({ preventScroll: true })
    })
  }
}

// 长按松开和两次轻触共用一条蓄力曲线。键盘可用两次原生按钮激活。
const timed = computed(() => props.skill === 'STONE' || (props.skill === 'FARM' && farmJob(state.value) === 'water'))
function toggle(id) {
  if (!props.active || state.value.done) return
  if (holding.value) {
    cancel()
    if (props.skill === 'STONE') act(id, pickForce(performance.now() - start))
    return
  }
  warn('')
  start = performance.now()
  holding.value = true
  if (props.skill === 'FARM') waterTimer = setInterval(() => act(id), gateSeconds * 1000)
}
function press(event, id) {
  if (!timed.value || event.button !== 0 || !event.isPrimary) return
  event.currentTarget.setPointerCapture(event.pointerId)
  toggle(id)
  pointer = event.pointerId
}
function release(event) {
  if (event.pointerId === pointer && holding.value && performance.now() - start >= 200) toggle(targets.value[0].id)
}
function clickSpot(event, id) {
  if (!timed.value) act(id)
  else if (event.detail === 0) toggle(id)
}
function arrows(event) {
  if (!props.active || props.skill !== 'RANCH' || state.value.done || event.altKey || event.metaKey || event.ctrlKey) return
  if (event.target !== document.body && !board.value?.contains(event.target)) return
  const delta = { ArrowDown: 5, ArrowUp: -5, ArrowLeft: -1, ArrowRight: 1 }[event.key]
  if (!delta) return
  event.preventDefault()
  const id = state.value.position + delta
  if (targets.value.some((spot) => spot.id === id)) act(id)
  else warn('blocked')
}
function reset() {
  cancel()
  clearTimeout(feedbackTimer)
  clearTimeout(warningTimer)
  clearTimeout(completeTimer)
  warning.value = ''
  hit.value = null
}
watch(
  () => [props.skill, props.tier, props.round],
  () => {
    reset()
    state.value = createField(props.skill, props.tier, props.round)
  },
)
watch(
  () => props.active,
  (active) => {
    if (!active) {
      reset()
      if (state.value.done && completeTimer) state.value = createField(props.skill, props.tier, props.round)
    }
  },
)
onMounted(() => {
  window.addEventListener('blur', cancel)
  window.addEventListener('keydown', arrows)
})
onUnmounted(() => {
  window.removeEventListener('blur', cancel)
  window.removeEventListener('keydown', arrows)
  reset()
})
</script>
<style scoped>
.field-hands,
.space {
  position: absolute;
  inset: 0;
  container-type: size;
  user-select: none;
  -webkit-user-select: none;
}
.space {
  inset: 106px 0 150px;
}
.layout {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  gap: min(2cqh, 20px);
}
.cue {
  color: #fff5da;
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  min-height: 48px;
  max-width: 97%;
  padding: 6px clamp(15px, 3cqw, 38px);
  gap: 10px;
  background: linear-gradient(87deg, #1d271b00, #24291de8 7%, #263227fa 50%, #222c21e6 93%, #24291d00);
  text-shadow: 0 2px 2px #1c180c;
  text-align: center;
  font: 700 clamp(15px, 2.4cqw, 22px)/1.35 var(--hs-font, serif);
}
.sample {
  width: clamp(43px, 9cqw, 63px);
  aspect-ratio: 1;
  object-fit: contain;
  padding: 3px;
  box-sizing: border-box;
  flex: none;
  border-radius: 50%;
  background: #ffe5a9;
  border: 2px solid #964929;
}
.instruction {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
}
.cue b {
  color: #ffda8f;
  white-space: nowrap;
  font-size: 0.88em;
}
.warning {
  color: #ffd090;
}
.board {
  position: relative;
  flex: none;
  width: min(97cqw, calc(166cqh - 145px), 790px);
  aspect-ratio: 540/320;
  touch-action: none;
}
.board .spot {
  background: none;
  box-shadow: none;
  padding: 0;
  border: 0;
  border-radius: 50%;
  position: absolute;
  width: 18%;
  min-width: 42px;
  min-height: 42px;
  height: 29%;
  transform: translate(-50%, -50%);
  touch-action: none;
  cursor: pointer;
  -webkit-touch-callout: none;
}
[data-field='FARM'] .spot:not([data-spot='3']) {
  width: 32%;
  height: 26%;
}
[data-field='STONE'] .spot {
  width: 23%;
  height: 37%;
  cursor: grab;
}
.board .spot:focus-visible {
  outline: 3px solid #ffe6a4;
  box-shadow: 0 0 0 5px #6d3718;
}
.board .spot:active {
  background: #fffad52a;
  cursor: grabbing;
}
@media (hover: hover) {
  .board .spot:hover {
    box-shadow: inset 0 0 0 2px #fff3aeab;
    background: #fffad512;
  }
}
.gauge {
  position: relative;
  width: 100%;
  height: 11px;
  border-radius: 4px;
  border: 1px solid #ffe9bb;
  background: linear-gradient(to right, #76523c 39%, #8aca4e 39% 79%, #b65737 79%);
}
.gauge i {
  position: absolute;
  inset: -4px auto -4px 0;
  width: 6px;
  transform: translateX(-50%);
  background: #fff9dd;
  box-shadow: 0 0 0 2px #4f321c;
  border-radius: 4px;
}
.charging {
  animation: sweep linear infinite alternate;
}
@keyframes sweep {
  to {
    left: 100%;
  }
}
@container (height <= 570px) and (width < 520px) {
  .space {
    inset: 98px 0 74px;
  }
}
@container (height <= 570px) and (width >= 520px) {
  .space {
    inset: 65px 0 100px;
  }
}
@container (height < 310px) and (width > 455px) {
  .layout {
    flex-direction: row-reverse;
    gap: 1cqw;
  }
  .board {
    width: min(164cqh, 60cqw);
  }
  .cue {
    max-width: 36cqw;
    flex-wrap: wrap;
    gap: 5px;
    font-size: clamp(14px, 2cqw, 18px);
  }
  .sample {
    width: 44px;
  }
}
</style>
