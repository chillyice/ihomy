<template>
  <div class="hearth" :data-stage="state.stage" :data-phase="state.phase">
    <div class="readings">
      <ol class="steps">
        <li v-for="i in 3" :key="i" :class="{ reached: state.stage >= i - 1 }">
          <span>{{ state.stage >= i || state.phase === 'done' ? '✓' : i }}</span> {{ t('stages.' + (base + i - 1)) }}
        </li>
      </ol>
      <div class="meter" role="meter" :aria-label="t(kind)" aria-valuemin="0" aria-valuemax="100" :aria-valuenow="Math.round(state.value)">
        <span>{{ t(kind) }}</span>
        <div class="scale" :class="{ danger: state.danger > 0 }">
          <i class="band" :style="{ left: low + '%', width: high - low + '%' }"></i>
          <b class="needle" :style="{ left: state.value + '%' }"></b>
        </div>
        <output>{{ Math.round(state.value) }}</output>
      </div>
      <div v-if="needsHold(state)" class="steady"><i :style="{ transform: 'scaleX(' + state.progress + ')' }" /></div>
    </div>
    <div class="vessel">
      <HearthArt
        :brew="state.brew"
        :stage="state.stage"
        :phase="state.phase"
        :value="state.value"
        :pressed="state.pressed"
        :low="low"
        :high="high"
        :flipping="flipping"
      />
    </div>
    <div class="playbar">
      <p role="status">{{ hint }}</p>
      <div v-if="failed">
        <button type="button" class="retry" @click="reset">{{ t('retry') }} ↻</button>
      </div>
      <div v-else-if="state.phase !== 'done'" class="actions">
        <button
          type="button"
          class="hold"
          :aria-pressed="state.pressed"
          :disabled="!active"
          @pointerdown="grab"
          @pointerup="release"
          @pointercancel="release"
          @lostpointercapture="release"
          @contextmenu.prevent
          @keydown.space.prevent="press"
          @keydown.enter.prevent="press"
          @keyup.space.prevent="release"
          @keyup.enter.prevent="release"
          @blur="release"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path v-if="!state.brew" d="M12 1C14 9 2 10 5 18Q8 23 12 23Q22 21 20 12L17 15Q19 7 12 1Z" />
            <path v-else d="M12 1C10 6 4 11 4 15A8 8 0 0 0 20 15Q20 11 12 1ZM8 14Q8 18 12 19L10 20Q5 18 8 14Z" />
          </svg>
          {{ t(!state.brew ? 'heat' : state.stage < 2 ? 'pour' : 'vent') }}
        </button>
        <button type="button" class="tend" :disabled="!ready || !active" @click="act">{{ action }}</button>
      </div>
    </div>
  </div>
</template>
<script setup>
import { computed, ref, onBeforeUnmount, watch, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import HearthArt from './HearthArt.vue'
import { newHearth, heatStep, hearthReady, needsHold, pressHearth, tendHearth } from './hearth'
import { hearthMessages } from './hearthMessages'
const props = defineProps({ skill: String, tier: Number, round: Number, item: String, active: Boolean })
const emit = defineEmits(['complete'])
const { t } = useI18n({ useScope: 'local', messages: hearthMessages })
const create = () => newHearth(props.skill, props.tier, props.round)
const state = ref(create()),
  flipping = ref(false)
const base = state.value.brew ? 3 : 0
const low = computed(() => state.value.zones[state.value.stage][0])
const high = computed(() => state.value.zones[state.value.stage][1])
const kind = computed(() => (!state.value.brew ? 'flame' : state.value.stage === 2 ? 'gas' : 'fluid'))
const failed = computed(() => ['spill', 'burn'].includes(state.value.phase))
const ready = computed(() => hearthReady(state.value))
const action = computed(() => t('actions.' + (base + state.value.stage)))
const hint = computed(() => {
  const s = state.value
  if (failed.value) return t(s.phase)
  if (s.phase === 'done') return t(s.brew ? 'sealed' : 'done') + ' · ' + props.item
  if (ready.value) return t('ready', { action: action.value })
  if (s.brew && s.stage < 2) return t('pourHint')
  if (s.brew && (s.value < low.value || s.value > high.value)) return t('ventHint')
  if (s.phase === 'idle') return t('light')
  if (s.value < low.value) return t('low')
  if (s.value > high.value) return t('high')
  return t('warm', { action: action.value })
})
let flipTimer, clock, pointer
function reset() {
  state.value = create()
}
function press() {
  if (props.active) pressHearth(state.value, true)
}
function grab(event) {
  if (!event.isPrimary || event.button !== 0) return
  pointer = event.pointerId
  event.currentTarget.setPointerCapture(pointer)
  press()
}
function release(event) {
  if (event?.pointerId != null && pointer !== event.pointerId) return
  pointer = null
  pressHearth(state.value, false)
}
function act() {
  if (!props.active || !tendHearth(state.value)) return
  flipping.value = true
  clearTimeout(flipTimer)
  flipTimer = setTimeout(() => {
    flipping.value = false
  }, 500)
  if (state.value.phase === 'done') emit('complete')
}
watch(
  () => props.active && state.value.phase === 'running',
  (running) => {
    clearInterval(clock)
    if (!running) {
      release()
      return
    }
    let previous = performance.now()
    clock = setInterval(() => {
      const now = performance.now()
      heatStep(state.value, Math.min(0.1, (now - previous) / 1000))
      previous = now
    }, 50)
  },
  { immediate: true },
)
onMounted(() => window.addEventListener('blur', release))
onBeforeUnmount(() => {
  window.removeEventListener('blur', release)
  clearInterval(clock)
  clearTimeout(flipTimer)
})
</script>
<style scoped>
.hearth {
  position: absolute;
  inset: 104px 0 146px;
  display: grid;
  grid-template-rows: auto minmax(0, 1fr) auto;
  gap: 9px;
  place-items: center;
  font: 600 16px/1.35 var(--hs-font);
  text-align: center;
  color: #fff3d4;
  user-select: none;
}
.readings,
.playbar p {
  background: linear-gradient(90deg, transparent, #1a2825ed 10%, #142b28f7 90%, transparent);
  padding: 7px 25px;
  box-sizing: border-box;
  max-width: 100%;
}
.readings {
  width: min(440px, 100%);
  padding-inline: clamp(22px, 6cqw, 42px);
}
.steps,
.meter,
.actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
}
.steps {
  padding: 0;
  margin: 0 0 8px;
  list-style: none;
  font-size: 15px;
  color: #d4ccb7;
}
.steps span {
  border: 1px solid currentColor;
  border-radius: 50%;
  display: inline-block;
  width: 20px;
  line-height: 20px;
  font-size: 13px;
}
.steps .reached {
  color: #ffdc92;
}
.reached span {
  background: #b04a27;
  color: #fff4d1;
}
.meter {
  font-size: 14px;
  gap: 10px;
  font-variant-numeric: tabular-nums;
}
.meter output {
  width: 3ch;
}
.scale {
  height: 13px;
  background: linear-gradient(90deg, #497a87, #244743 35%, #5f412e 72%, #cc5135);
  position: relative;
  flex: 1;
  border: 1px solid #ad9161;
  border-radius: 8px;
}
.band {
  position: absolute;
  top: -2px;
  bottom: -2px;
  background: #d99a37;
  border: 2px solid #fff4ad;
  box-shadow: 0 0 10px #ffc65988;
  border-radius: 4px;
}
.needle {
  position: absolute;
  width: 4px;
  top: -5px;
  bottom: -5px;
  transform: translateX(-50%);
  background: #fff;
  border-radius: 5px;
  box-shadow: 0 1px 5px #000;
}
.danger .needle {
  background: #ff632d;
}
.steady {
  height: 4px;
  border-radius: 4px;
  background: #0c1a17;
  margin: 7px 12% 0;
}
.steady i {
  display: block;
  transform-origin: left;
  width: 100%;
  height: 100%;
  background: #a7e397;
}
.vessel {
  height: 100%;
  min-height: 0;
  width: min(560px, 96%);
  position: relative;
  pointer-events: none;
}
.playbar {
  max-width: 100%;
}
.playbar p {
  margin: 0 auto 9px;
  width: fit-content;
  padding-inline: 34px;
  text-shadow: 0 1px 4px #181507;
}
.playbar button {
  color: #fff6d8;
  background: linear-gradient(#aa4e2d, #7b2919);
  border: 1px solid #ffdb8d;
  border-radius: 30px;
  font: 700 17px/1.2 var(--hs-font);
  padding: 11px 22px;
  min-height: 54px;
  min-width: 118px;
  box-shadow:
    inset 0 0 0 3px #37170d66,
    0 3px 6px #1e140fa1;
  cursor: pointer;
  touch-action: none;
  -webkit-touch-callout: none;
  user-select: none;
}
.playbar svg {
  width: 22px;
  vertical-align: middle;
  fill: #ffd274;
  margin-right: 6px;
}
.playbar .hold[aria-pressed='true'] {
  box-shadow: 0 0 20px #ffc664;
  background: #ca652d;
  transform: translateY(2px);
}
.playbar button:focus-visible {
  outline: 3px solid white;
  outline-offset: 3px;
}
.playbar .tend {
  background: #ffdd8f;
  color: #3e2017;
}
.playbar .tend:disabled {
  background: #293732;
  color: #c3b9a2;
  border-color: #857c68;
  cursor: default;
}
@container (max-width:500px) {
  .hearth {
    font-size: 14px;
  }
  .steps {
    font-size: 13px;
    gap: 10px;
  }
  .playbar button {
    font-size: 15px;
    padding-inline: 14px;
    min-width: 105px;
  }
}
@container (max-height:700px) {
  .hearth {
    gap: 4px;
  }
  .playbar button {
    min-height: 44px;
    padding-block: 6px;
  }
  .playbar p {
    margin-bottom: 5px;
    padding-block: 3px;
  }
  .steps {
    font-size: 13px;
    margin-bottom: 4px;
  }
  .readings {
    padding-block: 3px;
  }
}
@container (max-height:570px) and (max-width:519px) {
  .hearth {
    inset: 98px 0 74px;
  }
}
@container (max-height:570px) and (min-width:520px) {
  .hearth {
    inset: 58px 2% 57px;
    grid-template-columns: 52% 48%;
    grid-template-rows: 1fr 1fr;
  }
  .vessel {
    grid-column: 1;
    grid-row: 1/3;
  }
  .readings,
  .playbar {
    grid-column: 2;
  }
  .readings {
    align-self: end;
    padding-inline: 22px;
  }
  .playbar {
    align-self: start;
    font-size: 14px;
  }
  .playbar button {
    min-width: 80px;
    padding-inline: 12px;
    font-size: 14px;
  }
}
</style>
