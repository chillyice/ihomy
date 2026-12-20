<template>
  <div class="bb-board" @contextmenu.prevent @dblclick.prevent>
    <canvas
      ref="canvas"
      class="bb-field"
      :class="{ 'is-live': active }"
      :tabindex="active ? 0 : -1"
      :aria-label="text('aim')"
      @pointerdown="down"
      @pointermove="move"
      @pointerup="up"
      @pointercancel="cancel"
      @lostpointercapture="cancel"
      @keydown="keyboard"
    ></canvas>
    <div v-if="hint && !bomb && state.grid.length < 10" class="bb-hint" :class="{ 'has-combo': state.combo >= 2 }" aria-live="polite">
      {{ hint }}
    </div>
    <div class="bb-base">
      <button
        class="bb-swap"
        type="button"
        :disabled="!active || bomb"
        :aria-label="text('swap')"
        :title="text('swap')"
        @click="toggleSwap"
      >
        <BubbleOrb :value="swap ? state.current : state.next" />
        <span
          ><el-icon><Switch /></el-icon>{{ text('swap') }}</span
        >
      </button>
      <button
        class="bb-bomb"
        type="button"
        :disabled="!active || state.charge < 100"
        :class="{ 'is-full': state.charge === 100 }"
        :aria-label="text('charge', { n: state.charge })"
        :title="text('charge', { n: state.charge })"
        :aria-pressed="bomb"
        @click="toggleBomb"
      >
        <span class="bb-charge" :style="{ '--charge': state.charge + '%' }"><BubbleOrb :value="BOMB" /></span>
        <span>{{ bomb ? text('cancel') : state.charge === 100 ? text('bomb') : state.charge + '%' }}</span>
      </button>
    </div>
  </div>
</template>
<script setup>
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { Switch } from '@element-plus/icons-vue'
import { W, H, SX, SY, MAX_ANGLE } from '@/utils/games/bubbleEngine'
import { paintBoard, shotAnimation, SPLASH_MS } from '@/utils/games/bubblePainter'
import { BOMB } from '@/utils/games/bubbleArt'
import BubbleOrb from './BubbleOrb.vue'

const props = defineProps({
  state: { type: Object, required: true },
  active: Boolean,
  hint: String,
  text: { type: Function, required: true },
  sound: { type: Object, required: true },
})
const emit = defineEmits(['fire', 'impact', 'settled'])
const canvas = ref(null)
const bomb = ref(false)
const swap = ref(false)
let ctx,
  observer,
  animation,
  frame = 0,
  angle = 0,
  pointer = null
let startedAtCannon = false
let trails = []
const clamp = (a) => Math.max(-MAX_ANGLE, Math.min(MAX_ANGLE, a))

function schedule() {
  if (!frame && ctx) frame = requestAnimationFrame(draw)
}
function draw(now) {
  frame = 0
  if (animation) {
    const t = now - animation.started - animation.duration
    if (t >= 0 && !animation.impacted) {
      animation.impacted = true
      props.sound.impact(animation.result, animation.before)
      emit('impact', animation.result, animation.before)
    }
    const result = animation.result
    const terminal = result.state.status !== 'playing' || animation.handoff
    const victory = result.state.status === 'won' && result.state.mode === 'story'
    const duration = terminal ? (animation.reduced && !victory ? 320 : SPLASH_MS) : animation.reduced ? 40 : result.points ? SPLASH_MS : 200
    if (t >= (terminal ? duration : Math.min(duration, 110)) && !animation.settled) {
      animation.settled = true
      emit('settled')
    }
    if (t >= duration) animation = null
  }
  if (trails.length) trails = trails.filter((shot) => now - shot.started - shot.duration < SPLASH_MS)
  // 命中事件引起的 Vue 更新在这一帧绘制后才提交，用本发的结果避免残留一帧旧盘面。
  const state = animation?.result.state ?? props.state
  paintBoard(ctx, { state, angle, swap: swap.value, bomb: bomb.value, active: props.active, trails }, animation, now)
  if (animation || trails.length) schedule()
}
function reset(focus = false) {
  pointer = null
  angle = 0
  swap.value = bomb.value = false
  animation = null
  trails = []
  if (focus) focusBoard()
  schedule()
}
function animate(before, result, handoff) {
  pointer = null
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (reduced) trails = []
  else if (animation?.impacted && animation.splash && animation.result.points) trails = [...trails.slice(-1), animation]
  animation = shotAnimation(before, result, reduced)
  animation.handoff = handoff
  angle = animation.angle
  swap.value = bomb.value = false
  props.sound.fire(result)
  schedule()
}
defineExpose({ animate, reset })
function resize() {
  const el = canvas.value
  const factor = Math.min(4, Math.max(1, (el.clientWidth * (window.devicePixelRatio || 1)) / W))
  el.width = Math.round(W * factor)
  el.height = Math.round(H * factor)
  ctx = el.getContext('2d')
  ctx.setTransform(el.width / W, 0, 0, el.height / H, 0, 0)
  schedule()
}

function focusBoard() {
  canvas.value?.focus({ preventScroll: true })
}
function toggleSwap() {
  if (!props.active || bomb.value) return
  swap.value = !swap.value
  props.sound.swap()
  focusBoard()
}
function toggleBomb() {
  if (!props.active || props.state.charge !== 100) return
  bomb.value = !bomb.value
  if (bomb.value) props.sound.arm()
  else props.sound.click()
  focusBoard()
}
function aim(e) {
  const rect = canvas.value.getBoundingClientRect()
  const x = ((e.clientX - rect.left) * W) / rect.width - SX
  const y = SY - ((e.clientY - rect.top) * H) / rect.height
  if (y <= 15) return false
  angle = clamp(Math.atan2(x, y))
  schedule()
  return true
}
function down(e) {
  if (e.button !== 0 || !props.active || pointer !== null || !e.isPrimary) return
  props.sound.enable()
  focusBoard()
  pointer = e.pointerId
  canvas.value.setPointerCapture(pointer)
  startedAtCannon = !aim(e)
}
function move(e) {
  if (!props.active || (e.pointerId !== pointer && !(pointer === null && e.pointerType === 'mouse'))) return
  if (aim(e)) startedAtCannon = false
}
function cancel(e) {
  if (e.pointerId === pointer) pointer = null
}
function up(e) {
  if (pointer !== e.pointerId) return
  pointer = null
  if (props.active && (aim(e) || startedAtCannon)) fire()
}
function fire() {
  if (props.active) emit('fire', { angle, swap: swap.value, bomb: bomb.value })
}
function keyboard(e) {
  if (!props.active || e.ctrlKey || e.metaKey || e.altKey) return
  const k = e.key.toLowerCase()
  if (['arrowleft', 'arrowright', 'a', 'd'].includes(k)) {
    const direction = k === 'a' || k === 'arrowleft' ? -1 : 1
    angle = clamp(angle + direction * (e.shiftKey ? 0.008 : 0.032))
    schedule()
  } else if ([' ', 'enter', 'x', 'b', 'arrowdown', 'arrowup'].includes(k)) {
    if (!e.repeat) {
      props.sound.enable()
      if (k === 'x' || k === 'arrowdown') toggleSwap()
      else if (k === 'b' || k === 'arrowup') toggleBomb()
      else fire()
    }
  } else return
  e.preventDefault()
  e.stopPropagation()
}

// 游戏外壳把手柄输入发给 document，仍让弹窗和聊天输入框优先。
function gamepad(e) {
  if (
    e.target === document &&
    !document.querySelector('[role="dialog"]:not([aria-hidden="true"])') &&
    [document.body, canvas.value].includes(document.activeElement)
  )
    keyboard(e)
}

watch([() => props.state, () => props.active, bomb, swap], schedule, { flush: 'post' })
watch(
  () => props.active,
  (live) => {
    if (!live) pointer = null
  },
)
onMounted(() => {
  resize()
  observer = new ResizeObserver(resize)
  observer.observe(canvas.value)
  document.addEventListener('keydown', gamepad)
  if (props.active) focusBoard()
})
onBeforeUnmount(() => {
  document.removeEventListener('keydown', gamepad)
  observer?.disconnect()
  cancelAnimationFrame(frame)
  ctx = null
})
</script>
<style scoped>
.bb-board {
  width: 100%;
  aspect-ratio: 5 / 7;
  position: relative;
  border-radius: 4% / 3%;
  box-shadow:
    0 0 0 2px #8ceaf4,
    0 0 0 6px #146a9c,
    0 7px 0 5px #08386c,
    0 13px 32px #00194173,
    inset 0 0 34px #00173c69;
  background: linear-gradient(180deg, #032c59d4, #07426a8a 64%, #084778bd 76%, #062f59ed);
  container-type: inline-size;
}
.bb-field {
  display: block;
  width: 100%;
  height: 100%;
  position: absolute;
  inset: 0;
  touch-action: none;
  border-radius: inherit;
  outline: none;
}
.bb-field.is-live {
  cursor: crosshair;
}
.bb-field:focus-visible {
  outline: 2px solid #fff9b8;
  outline-offset: 3px;
}
.bb-hint {
  position: absolute;
  bottom: 26%;
  left: 50%;
  transform: translateX(-50%);
  pointer-events: none;
  max-width: 94%;
  border-radius: 22px;
  padding: 1.5cqw 3.5cqw;
  color: #e4fffc;
  background: #00254ac7;
  font-size: clamp(10px, 3.35cqw, 17px);
  font-weight: 700;
  text-align: center;
  text-wrap: balance;
  width: max-content;
}
.bb-hint.has-combo {
  left: 39%;
  max-width: 68%;
}
.bb-base {
  position: absolute;
  bottom: 1.8%;
  left: 3%;
  right: 3%;
  height: 17%;
  display: flex;
  justify-content: space-between;
  align-items: center;
  pointer-events: none;
}
.bb-base button {
  width: 23%;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1.1cqw;
  font: inherit;
  font-weight: 800;
  color: #edffff;
  font-size: clamp(10px, 3.2cqw, 17px);
  line-height: 1.2;
  background: none;
  border: 0;
  padding: 0;
  cursor: pointer;
  border-radius: 25%;
  pointer-events: auto;
  touch-action: manipulation;
}
.bb-base button:disabled {
  cursor: default;
}
.bb-base button:focus-visible {
  outline: 2px solid white;
}
.bb-base button:enabled:active {
  transform: translateY(2px);
}
.bb-swap .bb-orb {
  width: 11.5cqw;
}
.bb-swap span {
  display: flex;
  align-items: center;
  gap: 1cqw;
}
.bb-swap .el-icon {
  font-size: 1.2em;
}
.bb-charge {
  --charge: 0%;
  width: 14cqw;
  aspect-ratio: 1;
  background: conic-gradient(#ffdd50 var(--charge), #295b80 var(--charge));
  border-radius: 50%;
  padding: 1.1cqw;
}
.bb-charge .bb-orb {
  width: 100%;
}
.bb-bomb:not(.is-full) .bb-orb {
  opacity: 0.75;
}
.bb-bomb.is-full .bb-charge {
  position: relative;
  box-shadow:
    0 0 0 0.45cqw #fff9ce,
    0 0 4cqw #ffa521;
}
.bb-bomb[aria-pressed='true'] .bb-charge {
  background: #fff;
  box-shadow: 0 0 5cqw #ffb93d;
}
.bb-base .is-full {
  color: #fff082;
}
@media (prefers-reduced-motion: no-preference) {
  .bb-bomb.is-full .bb-charge {
    animation: charged 450ms cubic-bezier(0.23, 1.55, 0.44, 1);
  }
  .bb-bomb.is-full .bb-charge::after {
    content: '';
    position: absolute;
    inset: -2%;
    border-radius: 50%;
    border: 0.8cqw solid #fff094;
    animation: ping 1.65s ease-out infinite;
  }
  .bb-bomb[aria-pressed='true'] .bb-charge::after {
    animation-duration: 0.88s;
  }
}
@keyframes charged {
  0% {
    transform: scale(0.72) rotate(-24deg);
  }
  45% {
    transform: scale(1.17) rotate(9deg);
  }
}
@keyframes ping {
  from {
    opacity: 1;
    transform: scale(1);
  }
  74%,
  100% {
    opacity: 0;
    transform: scale(1.48);
  }
}
</style>
