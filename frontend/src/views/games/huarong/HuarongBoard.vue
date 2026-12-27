<template>
  <div ref="rim" class="hr-rim" @contextmenu.prevent @dblclick.prevent>
    <svg class="hr-brass" viewBox="0 0 436 560" fill="none" stroke="currentColor" aria-hidden="true">
      <defs>
        <g id="hr-corner" stroke-width="2" stroke-linejoin="round">
          <path d="M7 62V7H62M25 7v7h-7V7m-4 18H7m7 13v-8H7m23-16h8V7M42 12h32M12 42v32" />
          <path d="m12 9 3 3-3 3-3-3z" fill="currentColor" />
        </g>
      </defs>
      <use href="#hr-corner" />
      <use href="#hr-corner" transform="translate(436) scale(-1 1)" />
      <use href="#hr-corner" transform="translate(0 560) scale(1 -1)" />
      <use href="#hr-corner" transform="translate(436 560) scale(-1 -1)" />
      <path d="M82 10H201l6-4 6 4-6 4-6-4m153 0H235l-6-4-6 4 6 4 6-4M10 80v400m416-400v400" />
      <path d="m218 5 5 5-5 5-5-5z" fill="currentColor" />
    </svg>
    <div class="hr-gate" :class="{ escaped: isSolved(board) }">
      <span>{{ $t('games.huarong.exit') }}</span>
    </div>
    <div ref="grid" class="hr-grid" role="group" :aria-label="$t('games.huarong.board')" @click.self="emit('select', null)">
      <button
        v-for="({ id, w, h }, i) in PIECES"
        :key="id"
        type="button"
        class="hr-piece"
        :data-piece="id"
        :class="[
          { active: focused === i, free: legal.some((m) => m.piece === i), pulling: pulling === i },
          i === 0 ? 'lord' : i === 1 ? 'marshal' : i < 6 ? 'general' : 'soldier',
        ]"
        :style="{
          width: w * 25 + '%',
          height: h * 20 + '%',
          transform: 'translate(' + ((board[i] % 4) * 100) / w + '%, ' + (Math.floor(board[i] / 4) * 100) / h + '%)',
        }"
        :aria-label="$t('games.huarong.position', { name: name(i), row: Math.floor(board[i] / 4) + 1, column: (board[i] % 4) + 1 })"
        :aria-pressed="focused === i"
        :disabled="locked"
        @pointerdown="press($event, i)"
        @click="tap($event, i)"
        @keydown="onKey($event, i)"
      >
        <span class="hr-face">
          <img v-if="art[id]" :src="art[id]" alt="" draggable="false" />
          <span class="hr-name">{{ name(i) }}</span>
        </span>
      </button>
      <button
        v-for="action in targets"
        :key="action.dx + ',' + action.dy"
        type="button"
        class="hr-target"
        :class="{ guide: suggestion }"
        :style="targetPosition(board, action)"
        :aria-label="describe(action)"
        :disabled="locked"
        @click="emit('move', action)"
      >
        <svg
          :class="direction(action)"
          viewBox="0 0 40 40"
          fill="none"
          stroke="currentColor"
          stroke-width="3.5"
          stroke-linecap="round"
          stroke-linejoin="round"
          aria-hidden="true"
        >
          <path v-if="Math.abs(action.dx || action.dy) > 1" d="m11 10 10 10-10 10m10-20 10 10-10 10" />
          <path v-else d="M7 20h25M21 9l11 11-11 11" />
        </svg>
      </button>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { gsap } from 'gsap'
import { getMoves, PIECES, isSolved } from '@/utils/games/huarong'
import { direction, dragOffset, snapMove, targetPosition } from '@/utils/games/huarongInput'
import cao from '@/assets/games/huarong/cao.webp'
import guan from '@/assets/games/huarong/guan.webp'
import zhang from '@/assets/games/huarong/zhang.webp'
import zhao from '@/assets/games/huarong/zhao.webp'
import ma from '@/assets/games/huarong/ma.webp'
import huang from '@/assets/games/huarong/huang.webp'

const art = { cao, guan, zhang, zhao, ma, huang }
const props = defineProps({
  board: { type: Array, required: true },
  selected: Number,
  suggestion: Object,
  locked: Boolean,
  describe: { type: Function, required: true },
})
const emit = defineEmits(['select', 'move'])
const { t } = useI18n()
const name = (i) => t('games.huarong.pieces.' + (i < 6 ? PIECES[i].id : 'bing'))
const rim = ref(null)
const grid = ref(null)
const pulling = ref(null)
const focused = computed(() => props.suggestion?.piece ?? props.selected)
const legal = computed(() => getMoves(props.board))
const targets = computed(() =>
  pulling.value !== null ? [] : props.suggestion ? [props.suggestion] : legal.value.filter((m) => m.piece === focused.value),
)

let drag
let dragged = false
function press(e, piece) {
  if (drag || props.locked || e.button !== 0 || !e.isPrimary) return
  dragged = false
  drag = {
    piece,
    id: e.pointerId,
    node: e.currentTarget,
    x: e.clientX,
    y: e.clientY,
    unit: grid.value.getBoundingClientRect().width / 4,
    moves: legal.value.filter((m) => m.piece === piece),
  }
  window.addEventListener('pointermove', pull)
  window.addEventListener('pointerup', release)
  window.addEventListener('pointercancel', cancel)
  window.addEventListener('blur', cancel)
  window.addEventListener('resize', cancel)
}

function pull(e) {
  if (drag?.id !== e.pointerId) return
  const { piece, id, node, x, y, unit, moves } = drag
  const dx = e.clientX - x
  const dy = e.clientY - y
  if (!dragged) {
    if (Math.hypot(dx, dy) < 6) return
    dragged = true
    emit('select', piece)
    if (!moves.length) return
    pulling.value = piece
    if (e.buttons) node.setPointerCapture?.(id)
  }
  if (!moves.length) return
  const offset = dragOffset(moves, dx / unit, dy / unit)
  drag.offset = offset
  node.style.translate = offset.dx * unit + 'px ' + offset.dy * unit + 'px'
}

function cancel(e) {
  if (!drag || (e?.pointerId != null && drag.id !== e.pointerId)) return
  window.removeEventListener('pointermove', pull)
  window.removeEventListener('pointerup', release)
  window.removeEventListener('pointercancel', cancel)
  window.removeEventListener('blur', cancel)
  window.removeEventListener('resize', cancel)
  const { node, id } = drag
  if (node.hasPointerCapture?.(id)) node.releasePointerCapture(id)
  node.style.removeProperty('translate')
  drag = null
  pulling.value = null
}

function release(e) {
  if (drag?.id !== e.pointerId) return
  pull(e)
  const { piece, offset } = drag
  cancel()
  if (offset) emit('move', snapMove(piece, offset))
}

function tap(e, i) {
  if (dragged && e.detail) return
  emit('select', props.selected === i ? null : i)
}

const arrows = { ArrowRight: 'right', ArrowLeft: 'left', ArrowUp: 'up', ArrowDown: 'down' }
function onKey(e, piece) {
  if (e.altKey || e.ctrlKey || e.metaKey || !arrows[e.key] || drag) return
  e.preventDefault()
  const options = legal.value.filter((m) => m.piece === piece && direction(m) === arrows[e.key])
  const action = e.shiftKey ? options.at(-1) : options[0]
  if (action) emit('move', action)
  else emit('select', piece)
}

watch(
  () => [props.board, props.locked],
  () => cancel(),
)
let motion
onMounted(() => {
  motion = gsap.matchMedia()
  motion.add('(prefers-reduced-motion: no-preference)', () => {
    gsap.from(rim.value.querySelectorAll('.hr-face'), {
      y: -9,
      opacity: 0,
      duration: 0.26,
      stagger: 0.022,
      ease: 'power2.out',
      clearProps: 'opacity,transform',
    })
  })
})
onBeforeUnmount(() => {
  cancel()
  motion?.revert()
})
</script>

<style scoped>
.hr-rim {
  position: relative;
  width: 100%;
  aspect-ratio: 436 / 560;
  container-type: inline-size;
  isolation: isolate;
  /* 将木纹、黄铜角饰和出口限制在同一合成层，保留外阴影和棋子拖动。 */
  will-change: transform;
  border-radius: 4.2% / 3.3%;
  background:
    repeating-linear-gradient(3deg, transparent 0 3px, #f6a0440c 4px, #17060512 5px, transparent 7px 10px),
    linear-gradient(110deg, #663322, #915331 18%, #65301d 41%, #83462c 82%, #502415);
  box-shadow:
    inset 0 2px 2px #ffc17999,
    inset 0 -3px 4px #2b0e08b0,
    0 3px #371b13,
    0 9px 16px -6px #2f1e12a6,
    0 18px 34px -9px #50261152;
  touch-action: none;
}
.hr-rim::before,
.hr-face::after {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: inherit;
  pointer-events: none;
  background: var(--home-grain, none) center / 125px;
  opacity: 0.18;
}
.hr-brass {
  position: absolute;
  inset: 0;
  width: 100%;
  color: #efbd76;
  pointer-events: none;
}
.hr-grid {
  position: absolute;
  inset: 4.13cqw 4.13cqw auto;
  aspect-ratio: 4/5;
  background-color: #45261d;
  background-image:
    linear-gradient(to right, #af815326 1px, transparent 1px), linear-gradient(to bottom, #af815326 1px, transparent 1px),
    radial-gradient(#754831, #422318);
  background-size:
    25% 20%,
    25% 20%,
    100% 100%;
  box-shadow:
    0 1px 1px #ffcd8e80,
    0 -1px 1px #331006,
    inset 0 1cqw 2cqw #1e0f0b9c;
  border-radius: 2cqw;
}
.hr-gate {
  position: absolute;
  bottom: 0;
  left: 27.06%;
  width: 45.88%;
  height: 9.66cqw;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 2.5cqw;
  color: #ffe1a0;
  font-size: 4cqw;
  font-weight: 800;
  letter-spacing: 0.18em;
  text-indent: 0.18em;
  text-shadow: 0 1px 2px #3a130d;
  background: linear-gradient(#431d12, #a04825);
  box-shadow:
    inset 2px 0 #f4bc67,
    inset -2px 0 #f4bc67;
  border-radius: 0 0 1cqw 1cqw;
}
.hr-gate::before,
.hr-gate::after {
  content: '';
  width: 1.75cqw;
  height: 1.75cqw;
  border: solid currentColor;
  border-width: 0 0.6cqw 0.6cqw 0;
  transform: translateY(-25%) rotate(45deg);
}
.hr-gate.escaped {
  background: linear-gradient(#773818, #e48a27);
  color: #fff;
}
.hr-piece,
.hr-target {
  position: absolute;
  inset: 0 auto auto 0;
  border: 0;
  padding: 0;
  background: transparent;
  font: inherit;
  touch-action: none;
  transition:
    transform 155ms cubic-bezier(0.2, 0.8, 0.2, 1),
    translate 155ms cubic-bezier(0.2, 0.8, 0.2, 1);
  outline: none;
}
.hr-piece.free {
  cursor: grab;
}
.hr-piece.pulling {
  z-index: var(--z-sticky);
  cursor: grabbing;
  transition: none;
}
.hr-piece.active {
  z-index: var(--z-content);
}
.hr-face {
  --light: #719dba;
  --middle: #3d6c92;
  --low: #24486d;
  --edge: #16304c;
  display: flex;
  position: absolute;
  inset: 0.68cqw 0.64cqw 1.38cqw;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  gap: 2.4cqw;
  border-radius: 2.2cqw;
  box-shadow:
    inset 0 0.45cqw 0.45cqw #ffffff68,
    inset 0 -0.3cqw 0.4cqw #1807014d,
    0 0.79cqw var(--edge),
    0 1.1cqw 1cqw #170901ab;
  background: radial-gradient(ellipse at 38% 18%, var(--light), var(--middle) 58%, var(--low));
  color: #fff2ce;
  text-shadow:
    0 0.32cqw 0.5cqw var(--edge),
    0 1px var(--edge);
  pointer-events: none;
  transition:
    filter 0.15s,
    outline-color 0.15s;
}
.hr-face::before {
  content: '';
  position: absolute;
  inset: 1cqw;
  border: max(1px, 0.27cqw) solid #ffe6a075;
  border-radius: 1.4cqw;
}
.hr-face img {
  display: block;
  width: 96%;
  height: 55%;
  object-fit: contain;
  filter: drop-shadow(0 0.55cqw 0.4cqw #19080766);
}
.hr-name {
  line-height: 1;
  font-size: 5.7cqw;
  font-weight: 900;
  letter-spacing: 0.08em;
  text-indent: 0.08em;
  white-space: nowrap;
}
.lord .hr-face {
  --light: #ef8952;
  --middle: #ce4430;
  --low: #991f1c;
  --edge: #6e1611;
  gap: 0;
}
.lord .hr-face::before,
.marshal .hr-face::before {
  border-color: #ffdb86b3;
}
.lord img {
  width: 86%;
  height: 74%;
}
.lord .hr-name {
  font-size: 7.1cqw;
}
.marshal .hr-face {
  flex-direction: row;
  --light: #6ca789;
  --middle: #2f826c;
  --low: #145849;
  --edge: #0c392e;
  gap: 1.7cqw;
}
.marshal img {
  width: 44%;
  height: 94%;
}
.marshal .hr-name {
  font-size: 6.4cqw;
}
.soldier .hr-face {
  --light: #ffe195;
  --middle: #eeb65d;
  --low: #cb7e30;
  --edge: #964f20;
  color: #6f391a;
  text-shadow: 0 0.35cqw #ffe8ad;
}
.soldier .hr-name {
  display: grid;
  place-items: center;
  width: 70%;
  aspect-ratio: 1;
  border-radius: 50%;
  border: 0.43cqw solid #96511dad;
  box-shadow:
    0 0.24cqw #ffe6a7,
    inset 0 0.24cqw #ffe6a7;
  font-size: 8cqw;
}
:lang(en) .hr-name {
  font-size: 3.85cqw;
  letter-spacing: 0;
  text-indent: 0;
}
:lang(en) .general .hr-name {
  max-width: 90%;
  white-space: normal;
  line-height: 1.1;
}
:lang(en) .soldier .hr-name {
  font-size: 3.3cqw;
  width: 77%;
}
:lang(en) .lord .hr-name {
  font-size: 5.5cqw;
}
:lang(en) .hr-gate {
  letter-spacing: 0.04em;
}
.hr-piece:focus-visible .hr-face,
.hr-piece.active .hr-face {
  outline: 0.66cqw solid #ffed90;
  filter: brightness(1.13) drop-shadow(0 0 1cqw #ffb82b99);
}
.hr-piece.pulling .hr-face {
  filter: brightness(1.14) drop-shadow(0 1cqw 1.2cqw #16030080);
}
@media (hover: hover) {
  .hr-piece.free:enabled:hover .hr-face {
    filter: brightness(1.12);
  }
}
.hr-target {
  inset: auto;
  display: grid;
  place-items: center;
  color: #ffe7a4;
  cursor: pointer;
  border-radius: 2cqw;
  background: #ffd56a1a;
}
.hr-target:focus-visible,
.hr-target:enabled:hover {
  outline: 2px solid currentColor;
  outline-offset: -3px;
}
.hr-target.guide {
  color: #ffef85;
  background: #ffc44335;
}
.hr-target:disabled {
  cursor: default;
}
.hr-target svg {
  width: 12cqw;
  filter: drop-shadow(0 1px 2px #30140d);
}
.hr-target .left {
  transform: rotate(180deg);
}
.hr-target .up {
  transform: rotate(-90deg);
}
.hr-target .down {
  transform: rotate(90deg);
}
@media (prefers-reduced-motion: reduce) {
  .hr-piece,
  .hr-face {
    transition: none;
  }
}
</style>
