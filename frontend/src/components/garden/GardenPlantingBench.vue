<template>
  <div class="planting-scene" :inert="inert" :data-planting-stage="stage" @keydown.esc="escape">
    <div class="clay-pot" :class="{ 'pot-working': effect }">
      <img :src="potImage" class="pot-image" alt="" draggable="false" />
      <div v-if="stage !== 'pebbles'" class="pot-fill" :class="'fill-' + stage" aria-hidden="true">
        <i v-for="n in 3" :key="n" class="dimple"></i>
      </div>
      <i v-if="growing" class="pot-growth" :class="{ thirsty: plant.thirsty }" :style="plantStyle(plant)" aria-hidden="true"></i>
      <button
        ref="target"
        type="button"
        class="pot-target"
        :class="{ outlined: held, aligned }"
        data-garden-target="pot"
        :disabled="locked || (!held && stage !== 'done')"
        :aria-label="stage === 'done' ? t('gardenEntry.visitPot') : t('garden.planting.place', { item: toolName(held) })"
        @click="stage === 'done' ? emit('inspect') : dropAtPot()"
      >
        <span v-if="stage === 'done'" class="inspect-label">{{ t('gardenEntry.visitPot') }}</span>
      </button>
      <div v-if="effect" :key="effect" class="falling" :class="'fall-' + effect" aria-hidden="true">
        <i v-for="n in 11" :key="n" :style="{ '--particle': n - 6, '--delay': ((n * 7) % 11) * 18 + 'ms' }"></i>
      </div>
    </div>
    <button
      v-for="item in objects"
      :key="item.stage"
      :ref="(el) => rememberTool(item.stage, el)"
      type="button"
      class="garden-object"
      :class="[item.stage, { held: held === item.stage, working: effect === item.stage, returning: returning === item.stage }]"
      :data-garden-tool="item.stage"
      :aria-label="toolName(item.stage)"
      :aria-pressed="held === item.stage"
      :disabled="locked || stage === 'done'"
      @pointerdown="start($event, item.stage)"
      @click="choose($event, item.stage)"
    >
      <img :src="item.src" alt="" draggable="false" />
      <span class="tool-caption" aria-hidden="true">{{ toolName(item.stage) }}</span>
    </button>
    <div class="scene-instruction" aria-live="polite" aria-atomic="true">
      <span class="stage-progress" aria-hidden="true"
        ><i v-for="(item, index) in objects" :key="item.stage" :class="{ completed: index < progress, current: index === progress }"></i
      ></span>
      <span>{{ caption }}</span>
      <small v-if="costHint" class="cost-hint">{{ costHint }}</small>
      <button v-if="held && !locked" type="button" class="release" @click="cancel">{{ t('garden.bench.putBack') }}</button>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import potImage from '@/assets/garden/workbench/pot.webp'
import clay from '@/assets/garden/workbench/pebbles.webp'
import soil from '@/assets/garden/workbench/soil-sack.webp'
import shovel from '@/assets/garden/workbench/trowel.webp'
import packet from '@/assets/garden/workbench/seeds.webp'
import can from '@/assets/garden/workbench/watering-can.webp'
import room from '@/assets/garden/workbench/room.webp'
import roomPortrait from '@/assets/garden/workbench/room-portrait.webp'
import specimens from '@/assets/garden/yard-specimens.webp'
import { plantStyle } from './gardenSpecimen'

const props = defineProps({
  stage: { type: String, required: true },
  busy: Boolean,
  cropName: String,
  costHint: String,
  plant: Object,
  inert: Boolean,
})
const emit = defineEmits(['apply', 'inspect'])
const { t } = useI18n()
const landscapeBackground = `url("${room}")`
const portraitBackground = `url("${roomPortrait}")`
const plantAtlas = `url("${specimens}")`
const objects = [
  { stage: 'pebbles', src: clay },
  { stage: 'soil', src: soil },
  { stage: 'dig', src: shovel },
  { stage: 'seed', src: packet },
  { stage: 'water', src: can },
]
const growing = computed(() => props.stage === 'done' && props.plant?.cropCode && props.plant.stage > 0)
const target = ref(null)
const held = ref('')
const aligned = ref(false)
const effect = ref('')
const returning = ref('')
const message = ref('')
const buttons = new Map()
const progress = computed(() => (props.stage === 'done' ? objects.length : objects.findIndex((item) => item.stage === props.stage)))
const locked = computed(() => props.busy || props.inert || !!effect.value)
function toolName(kind) {
  return kind ? t('garden.planting.tools.' + kind) : ''
}
const caption = computed(() => {
  if (props.busy) return t('common.loading')
  if (growing.value) {
    const plant = props.plant
    const condition = plant.harvestable ? 'garden.book.ripe' : plant.thirsty ? 'garden.book.dry' : 'garden.book.stageNames.' + plant.stage
    return [props.cropName || plant.cropName, t(condition)].filter(Boolean).join(' · ')
  }
  if (message.value === 'wrong') return t('garden.planting.wrong', { item: toolName(props.stage) })
  if (message.value === 'miss') return t('garden.planting.miss')
  if (held.value && !effect.value) return t('garden.planting.carry', { item: toolName(held.value) })
  return t('garden.planting.steps.' + props.stage, { crop: props.cropName || t('garden.planting.seedling') })
})
let grip
let effectTimer
let returnTimer
let blockClick = false
let keyboardUse = false
let restoreKeyboardFocus = false
function rememberTool(kind, el) {
  if (el) buttons.set(kind, el)
  else buttons.delete(kind)
}
function translate(el, x, y) {
  el.style.setProperty('--dx', x + 'px')
  el.style.setProperty('--dy', y + 'px')
}
function detachPointer() {
  const active = grip
  grip = null
  if (active?.el.hasPointerCapture?.(active.id)) active.el.releasePointerCapture(active.id)
  window.removeEventListener('pointermove', move)
  window.removeEventListener('pointerup', finish)
  window.removeEventListener('pointercancel', interrupt)
  window.removeEventListener('resize', interrupt)
}
function putDown() {
  detachPointer()
  const previous = held.value
  const el = buttons.get(previous)
  if (el) {
    el.classList.add('returning')
    translate(el, 0, 0)
    returning.value = previous
    clearTimeout(returnTimer)
    returnTimer = setTimeout(() => {
      returning.value = ''
    }, 250)
  }
  held.value = ''
  aligned.value = false
}
function interrupt() {
  clearTimeout(effectTimer)
  effect.value = ''
  blockClick = true
  putDown()
}
function onHidden() {
  if (document.hidden) interrupt()
}
async function focusAfterPlacement() {
  await nextTick()
  if (!restoreKeyboardFocus || props.busy || props.inert) return
  restoreKeyboardFocus = false
  const next = props.stage === 'done' ? target.value : buttons.get(props.stage)
  next?.focus({ preventScroll: true })
}
function cancel() {
  if (effect.value) return true
  if (!held.value && !grip) return false
  const button = buttons.get(held.value)
  interrupt()
  message.value = ''
  button?.focus({ preventScroll: true })
  return true
}
function escape(event) {
  if (!cancel()) return
  event.stopPropagation()
  event.preventDefault()
}
defineExpose({ cancel })

function choose(event, kind) {
  if (locked.value || props.stage === 'done' || (event.detail && blockClick)) return
  if (held.value === kind) {
    cancel()
    return
  }
  putDown()
  message.value = ''
  keyboardUse = !event.detail
  held.value = kind
  if (keyboardUse) nextTick(() => target.value?.focus({ preventScroll: true }))
}
function start(event, kind) {
  if (!event.isPrimary || event.button !== 0 || locked.value || props.stage === 'done') return
  putDown()
  returning.value = ''
  const el = event.currentTarget
  el.classList.remove('returning')
  keyboardUse = false
  blockClick = false
  message.value = ''
  grip = { el, kind, id: event.pointerId, x: event.clientX, y: event.clientY, moved: false, rim: target.value.getBoundingClientRect() }
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', finish)
  window.addEventListener('pointercancel', interrupt)
  window.addEventListener('resize', interrupt)
}
function atPot(event) {
  const box = grip.rim
  return (
    ((event.clientX - box.left - box.width / 2) / (box.width / 2)) ** 2 +
      ((event.clientY - box.top - box.height / 2) / (box.height / 2)) ** 2 <=
    1
  )
}
function move(event) {
  if (grip?.id !== event.pointerId) return
  const dx = event.clientX - grip.x
  const dy = event.clientY - grip.y
  if (!grip.moved) {
    if (Math.hypot(dx, dy) < 4) return
    grip.moved = true
    grip.el.setPointerCapture(event.pointerId)
    held.value = grip.kind
  }
  translate(grip.el, dx, dy)
  aligned.value = atPot(event)
}
function finish(event) {
  if (grip?.id !== event.pointerId) return
  if (!grip.moved) {
    detachPointer()
    return
  }
  blockClick = true
  if (atPot(event)) dropAtPot()
  else {
    putDown()
    message.value = 'miss'
  }
}
function dropAtPot() {
  if (locked.value || !held.value) return
  if (held.value !== props.stage) {
    putDown()
    message.value = 'wrong'
    return
  }
  const stage = props.stage
  const el = buttons.get(stage)
  const old = el.getBoundingClientRect()
  const aim = target.value.getBoundingClientRect()
  const dx = parseFloat(el.style.getPropertyValue('--dx')) || 0
  const dy = parseFloat(el.style.getPropertyValue('--dy')) || 0
  detachPointer()
  effect.value = stage
  // Align the spout / blade / packet with the mouth while the contents fall.
  const tip = { pebbles: [0.86, 0.31], soil: [0.77, 0.24], dig: [0.06, 0.95], seed: [0.76, 0.18], water: [0.08, 0.12] }[stage]
  el.style.setProperty('--pivot-x', tip[0] * 100 + '%')
  el.style.setProperty('--pivot-y', tip[1] * 100 + '%')
  translate(
    el,
    dx + aim.left + aim.width * 0.5 - old.left - old.width * tip[0],
    dy + aim.top + aim.height * 0.4 - old.top - old.height * tip[1],
  )
  clearTimeout(effectTimer)
  effectTimer = setTimeout(
    async () => {
      if (props.stage === stage && !props.busy && !props.inert) {
        restoreKeyboardFocus = keyboardUse
        emit('apply', stage)
      }
      putDown()
      await nextTick()
      effect.value = ''
      focusAfterPlacement()
    },
    window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 60 : 650,
  )
}
watch(
  () => props.stage,
  () => {
    clearTimeout(effectTimer)
    message.value = ''
    effect.value = ''
    putDown()
  },
)
watch([() => props.busy, () => props.inert], ([busy, inert]) => {
  if (inert) restoreKeyboardFocus = false
  if ((busy || inert) && (held.value || grip || effect.value)) interrupt()
  else if (!busy && !inert) focusAfterPlacement()
})
onMounted(() => {
  window.addEventListener('blur', interrupt)
  document.addEventListener('visibilitychange', onHidden)
})
onBeforeUnmount(() => {
  clearTimeout(effectTimer)
  clearTimeout(returnTimer)
  detachPointer()
  window.removeEventListener('blur', interrupt)
  document.removeEventListener('visibilitychange', onHidden)
})
</script>

<style scoped>
.planting-scene {
  position: absolute;
  inset: 0;
  overflow: hidden;
  isolation: isolate;
  container-type: size;
  color: #372f21;
  background: #d7bc91 v-bind(landscapeBackground) center 72% / cover no-repeat;
  /* The sill is at 58% of the photograph. Account for the vertical crop on wide windows. */
  --sill-contact: calc(28cqh + max(14cqh, 8.75cqw));
  --table-contact: max(7cqh, calc(28cqh - max(16cqh, 10cqw)));
  --pivot-x: 50%;
  --pivot-y: 70%;
  --particle: 0;
}
.clay-pot {
  position: absolute;
  width: clamp(124px, 18cqw, 255px);
  left: 50%;
  bottom: var(--sill-contact);
  transform: translateX(-50%);
  pointer-events: none;
  --rim: 18%;
  --rim-width: 87%;
  --rim-height: 30%;
}
.planting-scene[inert] .scene-instruction {
  visibility: hidden;
}
.pot-image {
  display: block;
  width: 100%;
  pointer-events: none;
  user-select: none;
  filter: drop-shadow(2px 6px 3px #553c2538);
}
.pot-fill {
  position: absolute;
  left: 50%;
  top: var(--rim);
  width: var(--rim-width);
  height: var(--rim-height);
  transform: translate(-50%, -50%);
  border-radius: 50%;
  overflow: hidden;
  box-shadow: inset 0 3px 4px #2b190a6b;
  background-color: #63472b;
  background-image:
    radial-gradient(ellipse at 38% 30%, #a2855e 0 10%, transparent 25%), radial-gradient(ellipse at 70% 66%, #4b321f 0 7%, transparent 24%),
    radial-gradient(ellipse at 56% 44%, #786046, #48311b);
  background-size:
    5px 3px,
    7px 5px,
    100% 100%;
}
.fill-soil {
  background-color: #8b5a3f;
  background-image:
    radial-gradient(ellipse at 34% 30%, #c38b63 5%, #a16749 35%, #80523c 56%, transparent 66%),
    radial-gradient(ellipse at 70% 64%, #c18a61 2%, #9d6546 39%, #593923 70%);
  background-size:
    10% 27%,
    12% 32%;
}
.fill-done {
  background-color: #473623;
  background-image:
    radial-gradient(ellipse at 38% 25%, #8d795c 0 9%, transparent 22%), radial-gradient(ellipse at 63% 65%, #332c20 8%, transparent 28%),
    radial-gradient(ellipse at 38% 38%, #584533, #33291d);
}
.dimple {
  display: none;
}
.pot-growth {
  position: absolute;
  bottom: calc(100% - var(--rim) - 3%);
  left: 50%;
  width: 92%;
  aspect-ratio: 1;
  background: v-bind(plantAtlas) var(--sheet-x) var(--sheet-y) / 400% 200% no-repeat;
  transform: translateX(-50%) scale(var(--plant-scale));
  transform-origin: 50% 98%;
  pointer-events: none;
}
.pot-growth.thirsty {
  transform: translateX(-50%) scale(var(--plant-scale)) scale(1.03, 0.82);
  filter: saturate(0.7);
}
.fill-seed .dimple {
  display: block;
  position: absolute;
  left: 24%;
  top: 43%;
  width: 14%;
  height: 28%;
  border-radius: 50%;
  background: radial-gradient(ellipse at 43% 38%, #332416 8%, #49321c 55%, #735738);
  box-shadow: 0 1px 2px #a386616b;
}
.dimple:nth-child(2) {
  left: 46%;
  top: 24%;
}
.dimple:nth-child(3) {
  left: 65%;
  top: 49%;
}
.pot-target {
  position: absolute;
  top: var(--rim);
  left: 50%;
  width: 98%;
  height: 33%;
  min-height: 48px;
  transform: translate(-50%, -50%);
  pointer-events: auto;
  background: transparent;
  color: inherit;
  border: 2px solid transparent;
  border-radius: 50%;
  cursor: pointer;
}
.pot-target:disabled {
  pointer-events: none;
}
.inspect-label {
  display: inline-block;
  padding: 6px 12px;
  border: 1px solid #ad9474;
  background: #fff7e7;
  color: #473b2b;
  border-radius: 15px;
  font-size: 14px;
  line-height: 1.35;
}
.cost-hint {
  width: 100%;
  font-size: 12px;
  font-weight: normal;
  color: #67583e;
}
.pot-target.outlined {
  border: 2px dashed #fff8cc;
  box-shadow: 0 0 0 1px #665c38a0;
}
.pot-target.aligned,
.pot-target:focus-visible {
  border: 2px solid #fffbd9;
  outline: 3px solid #5b733c;
  outline-offset: 1px;
}
.garden-object {
  position: absolute;
  left: var(--x);
  bottom: var(--bottom);
  width: var(--w);
  padding: 0;
  border: 0;
  border-radius: 18%;
  background: transparent;
  line-height: 0;
  cursor: grab;
  touch-action: none;
  user-select: none;
  transform: translate(calc(-50% + var(--dx, 0px)), var(--dy, 0px));
  -webkit-tap-highlight-color: transparent;
}
.garden-object img {
  display: block;
  width: 100%;
  pointer-events: none;
  filter: drop-shadow(2px 4px 2px #4c331f42);
  transform-origin: 50% 70%;
  transition:
    transform 150ms ease,
    filter 150ms ease;
}
.garden-object:focus-visible {
  outline: 3px solid #fffadc;
  outline-offset: 3px;
  box-shadow: 0 0 0 5px #5b6546;
}
.garden-object:disabled {
  cursor: default;
}
.garden-object.held {
  z-index: 4;
  cursor: grabbing;
}
.garden-object.held img {
  filter: drop-shadow(4px 10px 6px #4c331f61);
  transform: rotate(-5deg);
}
.garden-object.returning {
  transition: transform 230ms cubic-bezier(0.2, 0.72, 0.24, 1);
}
.garden-object.working {
  transition: transform 150ms ease-out;
}
.garden-object.working img {
  animation: pour-tool 620ms ease both;
  transform-origin: var(--pivot-x) var(--pivot-y);
}
.garden-object.working.dig img {
  animation: dip-trowel 620ms ease both;
}
.garden-object.pebbles {
  --x: 30%;
  --bottom: calc(var(--table-contact) - 1cqh);
  --w: clamp(64px, 11cqw, 165px);
  --tilt: 68deg;
}
.garden-object.soil {
  --x: 15%;
  --bottom: var(--table-contact);
  --w: clamp(69px, 12cqw, 175px);
  --tilt: 66deg;
}
.garden-object.dig {
  --x: 31%;
  --bottom: var(--sill-contact);
  --w: clamp(73px, 12cqw, 175px);
  --tilt: -15deg;
}
.garden-object.seed {
  --x: 74%;
  --bottom: calc(var(--table-contact) - 1cqh);
  --w: clamp(65px, 9cqw, 130px);
  --tilt: 60deg;
}
.garden-object.water {
  --x: 73%;
  --bottom: var(--sill-contact);
  --w: clamp(80px, 16cqw, 230px);
  --tilt: -35deg;
}
.tool-caption {
  position: absolute;
  bottom: 100%;
  left: 50%;
  width: max-content;
  max-width: 145px;
  transform: translateX(-50%);
  padding: 4px 9px;
  border-radius: 4px;
  color: #403c2f;
  background: #fff9eaea;
  box-shadow: 0 2px 6px #4d39231a;
  line-height: 1.35;
  font-size: 13px;
  font-weight: 600;
  opacity: 0;
  pointer-events: none;
}
.garden-object:focus-visible .tool-caption {
  opacity: 1;
}
@media (hover: hover) {
  .garden-object:enabled:hover:not(.held) .tool-caption {
    opacity: 1;
  }
}
.falling {
  position: absolute;
  top: var(--rim);
  width: 48%;
  height: 30%;
  left: 26%;
  pointer-events: none;
  z-index: 5;
}
.falling i {
  position: absolute;
  left: calc(50% + var(--particle) * 6%);
  top: -54%;
  width: 8%;
  height: 14%;
  border-radius: 50%;
  background: #a4724c;
  box-shadow: inset -1px -1px 1px #593a264d;
  opacity: 0;
  animation: fall-grain 390ms var(--delay) ease-in both;
}
.fall-soil i,
.fall-dig i {
  background: #6e5031;
  width: 5%;
  height: 10%;
}
.fall-seed i {
  background: #d6ae6e;
  width: 4%;
  height: 9%;
}
.fall-water i {
  background: #c5e0dc;
  width: 3%;
  height: 26%;
  border-radius: 45%;
  box-shadow: 1px 0 #829e91;
}
.scene-instruction {
  position: absolute;
  bottom: max(15px, env(safe-area-inset-bottom));
  left: 50%;
  max-width: calc(100% - 24px);
  width: max-content;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 6px 12px;
  transform: translateX(-50%);
  padding: 9px 16px;
  border: 1px solid #b6a384;
  border-radius: 8px;
  background: #fcf5e5f5;
  color: #443e31;
  box-shadow: 0 3px 12px #50391f21;
  font-size: clamp(13px, 1.3cqw, 16px);
  font-weight: 550;
  line-height: 1.45;
  text-align: center;
}
.stage-progress {
  display: flex;
  gap: 4px;
}
.stage-progress i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #c6bb9d;
}
.stage-progress .completed {
  background: #748366;
}
.stage-progress .current {
  background: #926338;
  outline: 1px solid #926338;
  outline-offset: 2px;
}
.release {
  padding: 2px 4px;
  border: 0;
  background: transparent;
  color: #4f6644;
  font: inherit;
  text-decoration: underline;
  cursor: pointer;
}
@keyframes pour-tool {
  0% {
    transform: rotate(-5deg);
  }
  30%,
  68% {
    transform: rotate(var(--tilt));
  }
  100% {
    transform: none;
  }
}
@keyframes dip-trowel {
  0%,
  100% {
    transform: translateY(-3%) rotate(-5deg);
  }
  50% {
    transform: translateY(12%) rotate(9deg);
  }
}
@keyframes fall-grain {
  0% {
    opacity: 0;
    transform: translateY(-120%);
  }
  14% {
    opacity: 1;
  }
  85% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translateY(380%);
  }
}
@media (max-aspect-ratio: 4/5) {
  .planting-scene {
    background-image: v-bind(portraitBackground);
    --sill-contact: calc(28cqh + max(14cqh, 21cqw));
    --table-contact: max(8cqh, calc(28cqh - max(16cqh, 24cqw)));
  }
  .clay-pot {
    width: 35cqw;
  }
  .garden-object.pebbles {
    --x: 45%;
    --w: 24cqw;
  }
  .garden-object.soil {
    --x: 17%;
    --w: 22cqw;
  }
  .garden-object.dig {
    --x: 16%;
    --w: 24cqw;
  }
  .garden-object.seed {
    --x: 78%;
    --w: 19cqw;
  }
  .garden-object.water {
    --x: 83%;
    --w: 28cqw;
  }
  .scene-instruction {
    min-width: 80%;
    gap: 5px 9px;
  }
}
@media (max-height: 490px) and (min-aspect-ratio: 4/5) {
  .clay-pot {
    width: 43cqh;
  }
  .garden-object.water {
    --w: 31cqh;
  }
  .garden-object.soil,
  .garden-object.pebbles,
  .garden-object.dig {
    --w: 24cqh;
  }
  .garden-object.seed {
    --w: 18cqh;
  }
  .scene-instruction {
    bottom: 4px;
    padding-block: 4px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .garden-object,
  .garden-object img,
  .falling i {
    animation: none !important;
    transition: none !important;
  }
}
</style>
