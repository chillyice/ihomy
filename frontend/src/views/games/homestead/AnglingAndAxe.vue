<template>
  <section ref="root" class="bank" :data-phase="phase" :data-skill="skill">
    <button
      ref="field"
      type="button"
      class="play"
      :aria-label="t(verb) + ' · ' + t(cue)"
      :disabled="!active || phase === 'done'"
      @pointerdown.stop="pressPointer"
      @click.stop="accessibleClick"
      @contextmenu.prevent
      @dragstart.prevent
    >
      <AxeFishingArt ref="art" :wood="skill === 'WOOD'" />
      <span class="hands">
        <span class="info" role="status">
          <span v-if="skill === 'WOOD'" class="count">{{ t('shots', { n: hits, total: game.cuts }) }}</span>
          <span v-if="phase === 'hooked'" class="lines" aria-hidden="true">
            <span
              >{{ t('tension') }}<i class="track strain" :class="{ tight: danger }"><i ref="tension"></i></i
            ></span>
            <span
              >{{ t('haul') }}<i class="track"><i ref="progress"></i></i
            ></span>
          </span>
          <span :class="{ urgent: danger }">{{ t(cue) }}</span>
        </span>
        <span v-if="!final" class="seal" :class="{ hot: danger, held }">
          {{ t(verb) }}<kbd>{{ t('key') }}</kbd>
        </span>
      </span>
    </button>
  </section>
</template>

<script setup>
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import AxeFishingArt from './AxeFishingArt.vue'
import { axeFishingMessages } from './axeFishingMessages'
import { advanceOutdoor, chopBand, outdoorPress, outdoorRelease, outdoorRound } from './axeFishing'

const props = defineProps({
  skill: { type: String, required: true },
  tier: { type: Number, default: 1 },
  round: { type: Number, default: 0 },
  active: { type: Boolean, default: true },
  item: String,
})
const emit = defineEmits(['complete'])
const { t } = useI18n({ useScope: 'local', messages: axeFishingMessages })
const root = ref(),
  field = ref(),
  art = ref(),
  progress = ref(),
  tension = ref()
const phase = ref(''),
  cue = ref(''),
  hits = ref(0),
  held = ref(false)
const final = computed(() => ['fall', 'land', 'done'].includes(phase.value))
const danger = computed(() => ['bite', 'ease', 'snap', 'late', 'early', 'weak', 'over', 'cutNow'].includes(cue.value))
const verb = computed(() => {
  if (props.skill === 'WOOD') return held.value ? 'chop' : 'axe'
  if (phase.value === 'hooked') return cue.value === 'ease' ? 'unwind' : 'wind'
  if (phase.value === 'cast') return cue.value === 'cast' ? 'throw' : 'retry'
  return phase.value === 'bite' ? 'hook' : 'wait'
})
// 帧内只移动道具和两条标尺。Vue 在动作切换、命中或张力越界时更新文字。
let game,
  frame,
  last,
  observer,
  motion,
  source = null,
  finished = false
function reflect() {
  const { phase: p, hits: n, held: down, tension: pull, feedback } = game
  let hint = p
  if (p === 'lift') {
    const { low, high } = chopBand(game)
    if (game.power >= low && game.power <= high) hint = 'cutNow'
  } else if (p === 'hooked') {
    hint = pull >= 0.69 ? 'ease' : pull < 0.24 && !down ? 'reel' : 'hooked'
    if (tension.value) tension.value.style.transform = 'scaleX(' + pull + ')'
    if (progress.value) progress.value.style.transform = 'scaleX(' + game.progress + ')'
  } else if ((['impact', 'cast', 'miss'].includes(p) || (p === 'ready' && feedback !== 'hit')) && feedback) hint = feedback
  else if (p === 'done') hint = game.wood ? 'fall' : 'land'
  if (phase.value !== p) phase.value = p
  if (cue.value !== hint) cue.value = hint
  if (hits.value !== n) hits.value = n
  if (held.value !== down) held.value = down
  art.value?.paint(game)
}

function start() {
  if (!frame && props.active && !finished && !document.hidden && !['ready', 'cast'].includes(game.phase)) {
    last = performance.now()
    frame = requestAnimationFrame(step)
  }
}
function step(time) {
  if (!props.active || document.hidden || !frame) return
  frame = undefined
  advanceOutdoor(game, time - last)
  last = time
  reflect()
  if (game.phase === 'done' && !finished) {
    finished = true
    emit('complete')
  } else if (!['ready', 'cast'].includes(game.phase)) frame = requestAnimationFrame(step)
}
function hold(key) {
  if (!props.active || finished || source !== null) return
  source = key
  outdoorPress(game)
  reflect()
  start()
}
function release(key, cancelled = false) {
  if (source !== key) return
  source = null
  outdoorRelease(game, cancelled)
  reflect()
  start()
}
function pressPointer(event) {
  if (event.button !== 0 || !event.isPrimary) return
  if (event.isTrusted) event.currentTarget.setPointerCapture?.(event.pointerId)
  hold(event.pointerId)
}
function up(event) {
  release(event.pointerId, event.type === 'pointercancel')
}
function keyDown(event) {
  if (event.repeat || event.defaultPrevented || event.altKey || event.ctrlKey || event.metaKey) return
  if (event.code !== 'Space' && event.code !== 'Enter') return
  if (event.target !== field.value && event.target !== document.body && event.target !== root.value?.closest('.atlas')) return
  if (!props.active || root.value.closest('[inert]')) return
  // Element Plus 会为已关闭的弹窗保留隐藏的外层。
  const modals = document.querySelectorAll('[aria-modal="true"]:not([aria-hidden="true"])')
  if (Array.from(modals).some((dialog) => dialog.getClientRects().length)) return
  event.preventDefault()
  hold(event.code)
}
function keyUp(event) {
  release(event.code)
}
function accessibleClick(event) {
  // 屏幕阅读器产生无指针的 click，可用两次激活代替长按。
  if (event.detail !== 0 || (source !== null && source !== 'access')) return
  if (source === 'access') release('access')
  else {
    hold('access')
    if (!game.held) release('access')
  }
}
function pause() {
  if (frame) cancelAnimationFrame(frame)
  frame = undefined
  source = null
  outdoorRelease(game, true)
  reflect()
}
function resume() {
  if (!document.hidden) start()
}
function visibility() {
  if (document.hidden) pause()
  else resume()
}
function setMotion() {
  game.gentle = motion.matches
  reflect()
}
function reset() {
  if (frame) cancelAnimationFrame(frame)
  frame = undefined
  source = null
  finished = false
  game = outdoorRound(props.skill, props.tier, props.round, motion?.matches)
  reflect()
}
watch(() => [props.skill, props.tier, props.round], reset, { immediate: true })
watch(
  () => props.active,
  (on) => (on ? resume() : pause()),
)
const events = { pointerup: up, pointercancel: up, keydown: keyDown, keyup: keyUp, blur: pause, focus: resume }
onMounted(() => {
  motion = window.matchMedia('(prefers-reduced-motion: reduce)')
  setMotion()
  motion.addEventListener('change', setMotion)
  observer = new ResizeObserver(() => art.value?.paint(game, true))
  observer.observe(field.value)
  Object.entries(events).forEach(([type, fn]) => window.addEventListener(type, fn))
  document.addEventListener('visibilitychange', visibility)
})
onBeforeUnmount(() => {
  cancelAnimationFrame(frame)
  observer.disconnect()
  motion.removeEventListener('change', setMotion)
  Object.entries(events).forEach(([type, fn]) => window.removeEventListener(type, fn))
  document.removeEventListener('visibilitychange', visibility)
})
</script>
<style scoped>
.bank {
  position: absolute;
  inset: 0;
  pointer-events: none;
  container-type: size;
  isolation: isolate;
}
.bank button.play {
  position: absolute;
  inset: 106px 0 150px;
  overflow: visible;
  pointer-events: auto;
  user-select: none;
  -webkit-touch-callout: none;
  -webkit-tap-highlight-color: transparent;
  touch-action: none;
  cursor: pointer;
  background: none;
  border: 0;
  border-radius: 0;
  padding: 0;
  min-height: 0;
  color: #fff5d5;
  box-shadow: none;
  font: 600 clamp(15px, 1.3cqw, 20px)/1.25 var(--hs-font);
  text-shadow: 0 1px 3px #20160c;
  text-align: center;
}
.bank button.play:is(:hover, :focus-visible) {
  box-shadow: none;
  filter: none;
}
.bank button.play:focus-visible {
  outline: none;
}
.bank button.play:disabled {
  pointer-events: none;
  opacity: 1;
}
.hands {
  position: absolute;
  inset: auto 0 0;
  margin: auto;
  width: fit-content;
  max-width: calc(100% - 20px);
  display: flex;
  align-items: center;
  gap: 20px;
  isolation: isolate;
  padding: 7px 25px;
  box-sizing: border-box;
}
.hands:before,
.seal:before {
  content: '';
  position: absolute;
  inset: -5px -12px;
  background: #102f28f2;
  clip-path: polygon(
    0 10%,
    4% 5%,
    2% 2%,
    23% 4%,
    78% 1%,
    98% 5%,
    97% 10%,
    100% 11%,
    99% 38%,
    100% 65%,
    98% 79%,
    100% 90%,
    93% 94%,
    97% 97%,
    72% 95%,
    42% 100%,
    2% 95%,
    3% 82%,
    0 80%,
    1% 43%
  );
  box-shadow: inset 0 0 12px #fff4bf3d;
  z-index: -1;
}
.info {
  display: grid;
  gap: 4px;
}
.count {
  color: #ffd383;
  font-size: 0.87em;
}
.urgent {
  color: #ffdc85;
}
.seal {
  position: relative;
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 7px;
  min-height: 44px;
  padding: 1px 12px;
  isolation: isolate;
  white-space: nowrap;
}
.seal:before {
  inset: -1px -2px;
  background: #a53621;
}
.seal.held:before {
  background: #985711;
}
.seal.hot:before {
  background: #d64d1e;
}
.play:focus-visible .seal {
  outline: 2px solid #fff3ae;
  outline-offset: 3px;
}
kbd {
  font: inherit;
  font-size: 0.72em;
  border: 1px solid #ffdfa596;
  border-radius: 4px;
  padding: 2px 6px;
}
.lines {
  display: flex;
  gap: 10px;
  font-size: 0.78em;
  color: #fff0c1;
  white-space: nowrap;
}
.lines span {
  display: flex;
  gap: 4px;
  align-items: center;
  flex: 1;
  min-width: clamp(72px, 15cqw, 128px);
}
.tight.track i {
  background: #ff744e;
}
.track {
  display: block;
  position: relative;
  flex: 1;
  min-width: 30px;
  height: 7px;
  border-radius: 5px;
  background: #102123;
  outline: 1px solid #ffd8837a;
}
.track i {
  position: absolute;
  inset: 0;
  border-radius: 5px;
  transform-origin: left center;
  transform: scaleX(0);
  background: #83dfbd;
}
.strain {
  background: linear-gradient(to right, #14221d 69%, #a83f29 69%);
}
.strain i {
  background: #ffd878;
}
.strain:after {
  content: '';
  position: absolute;
  left: 69%;
  top: -2px;
  bottom: -2px;
  width: 2px;
  background: #ff7845;
}
@container (max-width:600px) {
  .hands {
    gap: 9px;
    padding: 5px 12px;
  }
  .seal {
    padding: 2px 10px;
  }
  .lines {
    gap: 6px;
  }
  kbd {
    display: none;
  }
}
@container (max-width:370px) {
  .hands {
    font-size: 13px;
  }
  .lines span {
    min-width: 60px;
  }
  .seal {
    padding: 1px 5px;
  }
}
@container (max-height:570px) and (max-width:519px) {
  .bank button.play {
    inset: 98px 0 74px;
  }
}
@container (max-height:570px) and (min-width:520px) {
  .bank button.play {
    inset: 65px 0 100px;
  }
  .hands {
    gap: 12px;
    padding: 0 12px;
    font-size: 14px;
  }
  .hands:before {
    inset: -6px -20px;
  }
  .info {
    gap: 2px;
  }
  kbd {
    display: none;
  }
}
@media (pointer: coarse) {
  kbd {
    display: none;
  }
}
</style>
