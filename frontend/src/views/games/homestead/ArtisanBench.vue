<template>
  <div class="artisan" :data-art="skill" :inert="!active" @pointerdown.stop @wheel.stop>
    <div class="bench-wrap">
      <div class="bench" :class="{ completed: game.done }">
        <div class="guidance" role="status" aria-live="polite">
          <strong>{{ t(benchCue(game)) }}</strong>
          <span v-if="skill === 'ALCHEMY'">{{ t('measure', { n: game.weight, target: game.target }) }}</span>
          <span v-else>{{ game.step }} / {{ total }}</span>
        </div>
        <div
          ref="work"
          class="work"
          :class="{ stumble: game.hint }"
          @pointermove="move"
          @pointerup="up"
          @pointercancel="clearGesture"
          @lostpointercapture.self="clearGesture"
        >
          <ArtisanDrawing :game="game" :drag="drag" :swing="swing" :position="position" />
          <template v-if="skill === 'CRAFT'">
            <template v-for="(x, i) in jointX" :key="i">
              <button
                type="button"
                class="grain"
                v-if="!game.joints.includes(i)"
                :style="at(x, 128)"
                :aria-label="t('fit', { shape: t(shapes[i]) })"
                @click="act('fit', i)"
              />
              <button
                type="button"
                class="grain tenon"
                v-if="!game.joints.includes(game.pieces[i])"
                :aria-pressed="game.picked === i"
                :style="at(x, 301)"
                :aria-label="t('pick', { shape: t(shapes[game.pieces[i]]) })"
                @pointerdown="down($event, i)"
                @click="select($event, 'pick', i)"
              />
            </template>
          </template>
          <template v-else-if="skill === 'SEWING'">
            <button
              type="button"
              v-for="([x, y], i) in needlePoints"
              :key="i"
              class="stitch"
              :data-hole="i"
              :style="at(x, y)"
              :aria-current="game.holes[game.step] === i ? 'step' : null"
              :aria-label="game.holes[game.step] === i ? t('target') : t('hole', { n: i + 1 })"
              @pointerdown="down($event, i)"
              @click="select($event, 'sew', i)"
            />
          </template>
          <template v-else-if="skill === 'SMITH'">
            <div class="heat" :style="at(340, 48)">
              {{ t('fire', { n: game.heat }) }}<span class="meter"><i :style="{ transform: 'scaleX(' + game.heat / 100 + ')' }" /></span>
            </div>
            <template v-if="game.step < total">
              <button type="button" class="tool" :style="at(89, 262)" @click="act('pump')">
                <span>{{ t('bellows') }}</span>
              </button>
              <button
                type="button"
                v-for="(x, i) in strikeX"
                :key="i"
                class="strike"
                :style="at(x, 212)"
                :aria-label="game.strikes[game.step] === i ? t('hotspot') : t('strike', { n: i + 1 })"
                :aria-current="game.strikes[game.step] === i ? 'step' : null"
                @click="act('hammer', i)"
              />
            </template>
            <button type="button" v-else-if="!game.done" class="tool" :style="at(570, 270)" @click="act('quench')">
              <span>{{ t('water') }}</span>
            </button>
          </template>
          <template v-else>
            <span class="reading" :style="at(190, 166 + tilt)">{{ t('weight', { n: game.target }) }}</span>
            <span class="reading" :style="at(470, 166 - tilt)">{{ t('weight', { n: game.weight }) }}</span>
            <button
              type="button"
              class="scoop"
              v-for="(n, i) in doses"
              :key="i"
              :disabled="game.weight >= game.target"
              :style="at(jointX[i], 327)"
              :aria-label="t('dose', { herb: t(herbs[i]), n })"
              @click="act('dose', i)"
            >
              <span>+{{ n }}</span>
            </button>
            <button type="button" class="seal" v-if="game.weight === game.target" :style="at(330, 214)" @click="act('seal')">
              <span>{{ t('close') }}</span>
            </button>
            <button type="button" v-else-if="game.weight" class="undo" :style="at(330, 214)" @click="act('undo')">
              <span>↶ {{ t('remove') }}</span>
            </button>
          </template>
        </div>
      </div>
    </div>
  </div>
</template>
<script setup>
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import { artisanMessages } from './artisanMessages'
import { prepareBench, workBench, benchCue, balanceTilt, doses, jointX, needlePoints, strikeX } from './artisanBench'
import ArtisanDrawing from './ArtisanDrawing.vue'
const props = defineProps({
  skill: { type: String, required: true },
  tier: { type: Number, default: 1 },
  round: { type: Number, default: 0 },
  active: { type: Boolean, default: true },
  item: String,
})
const emit = defineEmits(['complete'])
const { t } = useI18n({ useScope: 'local', messages: artisanMessages })
const shapes = ['dovetail', 'round', 'cross']
const herbs = ['leaf', 'berry', 'root']
const game = ref(prepareBench(props.skill, props.tier, props.round))
const total = computed(() => game.value.strikes?.length || game.value.holes?.length || 3)
const work = ref()
const swing = ref(0)
const position = ref(0)
const drag = ref(null)
const tilt = computed(() => balanceTilt(game.value))
const at = (x, y) => ({ left: x / 6.6 + '%', top: y / 4.2 + '%' })
let emitted = false
let cooling, finish
let stroke
let suppress = false
watch(
  () => [props.skill, props.tier, props.round],
  () => {
    clearTimeout(finish)
    clearGesture()
    emitted = false
    game.value = prepareBench(props.skill, props.tier, props.round)
  },
)
watch(
  [() => props.active, () => props.skill, () => game.value.done],
  ([active, skill, done]) => {
    clearInterval(cooling)
    clearTimeout(finish)
    if (!active) {
      clearGesture()
      return
    }
    if (done && !emitted) {
      finish = setTimeout(() => {
        if (!props.active || emitted || !game.value.done) return
        emitted = true
        emit('complete')
      }, 520)
    } else if (!done && skill === 'SMITH') cooling = setInterval(() => act('cool'), 1350)
  },
  { immediate: true },
)
onBeforeUnmount(() => {
  clearInterval(cooling)
  clearTimeout(finish)
})
function act(action, n) {
  if (!props.active || game.value.done) return
  const next = workBench(game.value, action, n)
  if (action === 'hammer' || action === 'pump') {
    position.value = action === 'pump' ? -1 : n
    swing.value++
  }
  game.value = next
}
// 按下时不抢占点击。只有真正移动后才捕获指针，松开时在原画坐标中判断落点。
function clearGesture() {
  stroke = null
  drag.value = null
}
function down(e, n) {
  if (e.button !== 0 || !e.isPrimary || !props.active || game.value.done) return
  suppress = false
  stroke = { n, id: e.pointerId, x: e.clientX, y: e.clientY }
}
function select(e, action, n) {
  if (!suppress || !e.detail) act(action, n)
  suppress = false
}
function move(e) {
  if (!stroke || stroke.id !== e.pointerId || !e.buttons || !props.active || game.value.done) return
  if (!stroke.started) {
    if (Math.hypot(e.clientX - stroke.x, e.clientY - stroke.y) < 6) return
    stroke.started = true
    suppress = true
    work.value.setPointerCapture(e.pointerId)
    act(props.skill === 'CRAFT' ? 'pick' : 'sew', stroke.n)
  }
  const rect = work.value.getBoundingClientRect()
  const x = ((e.clientX - rect.left) * 660) / rect.width,
    y = ((e.clientY - rect.top) * 420) / rect.height
  if (props.skill === 'SEWING') {
    const next = game.value.holes[game.value.step]
    const point = needlePoints[next]
    if (point && Math.hypot(x - point[0], y - point[1]) < 42) act('sew', next)
  }
  drag.value = { x, y, n: stroke.n }
}
function up(e) {
  if (!stroke || e.pointerId !== stroke.id) return
  if (stroke.started && props.skill === 'CRAFT' && drag.value) {
    const target = jointX.findIndex((x) => Math.abs(x - drag.value.x) < 91)
    if (target >= 0 && Math.abs(drag.value.y - 128) < 86) act('fit', target)
  }
  clearGesture()
}
</script>
<style scoped>
.artisan {
  position: absolute;
  inset: 0;
  container-type: size;
  user-select: none;
  touch-action: none;
  pointer-events: none;
  font: 600 16px/1.26 var(--hs-font);
  color: #fff6d8;
}
.bench-wrap {
  position: absolute;
  inset: 106px 0 150px;
  container-type: size;
  display: grid;
  place-items: center;
}
.bench {
  width: min(98cqw, calc(148cqh - 80px), 880px);
  min-width: min(98cqw, 252px);
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  justify-items: center;
  gap: 8px;
}
.guidance {
  display: flex;
  gap: 0.62em;
  align-items: center;
  justify-content: center;
  text-align: center;
  width: max-content;
  max-width: 100%;
  padding: 10px 24px;
  font-size: clamp(14px, 2.4cqw, 20px);
  text-shadow: 0 2px 3px #201c0f;
  box-sizing: border-box;
  position: relative;
  isolation: isolate;
}
.guidance::before,
.work button span::before,
.heat::before {
  content: '';
  position: absolute;
  inset: -3px -7px;
  z-index: -1;
  background: #102f28f2;
  mask: linear-gradient(90deg, transparent, black 7% 93%, transparent);
  border-top: 1px solid #e6ba7185;
  border-bottom: 1px solid #e6ba7185;
  border-radius: 12% / 32%;
}
.guidance span {
  white-space: nowrap;
  color: #ffe1a0;
}
.guidance strong {
  min-width: 0;
  white-space: normal;
  overflow-wrap: anywhere;
}
.work {
  position: relative;
  width: 100%;
  aspect-ratio: 660/420;
  touch-action: none;
  pointer-events: auto;
}
.work button,
.heat,
.reading {
  position: absolute;
  transform: translate(-50%, -50%);
  color: inherit;
  font: inherit;
  font-size: clamp(13px, 1.8cqw, 18px);
  line-height: 1;
  outline-offset: 1px;
  white-space: nowrap;
}
.artisan .work button {
  background: none;
  cursor: pointer;
  min-width: 44px;
  min-height: 44px;
  border: 0;
  padding: 0;
  box-shadow: none;
  border-radius: 18px;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}
.work button:focus-visible {
  outline: 3px solid #fff3ac;
  box-shadow: 0 0 3px 4px #803f21;
}
.work button:disabled {
  cursor: default;
}
.work button:not(:disabled):hover {
  background: #fffadd20;
}
.work .grain {
  width: 24%;
  height: 34%;
}
.work .tenon {
  cursor: grab;
}
.work .stitch {
  width: 13%;
  aspect-ratio: 1;
  border-radius: 50%;
}
.work .strike {
  width: 15.5%;
  height: 22%;
}
.work .tool {
  width: 24%;
  height: 54%;
}
.work .scoop {
  width: 23%;
  height: 36%;
}
.work button span,
.heat {
  position: relative;
  padding: 7px 12px;
  isolation: isolate;
  text-shadow: 0 1px 3px #341302;
}
.work button span::before {
  background: #90341c;
}
.work button:disabled span::before {
  background: #58473a;
}
.work .undo,
.work .seal {
  align-items: center;
}
.work .undo span::before {
  background: #1d443b;
}
.heat {
  position: absolute;
  text-align: center;
  min-width: 20%;
}
.meter {
  display: block;
  height: 5px;
  background: #0d211d;
  margin-top: 4px;
  position: relative;
}
.meter i {
  display: block;
  transform-origin: left;
  height: 100%;
  background: linear-gradient(90deg, #c03210, #ffac44, #ffe88a);
  transition: transform 0.2s;
}
.meter::after {
  content: '';
  position: absolute;
  left: 40%;
  top: -2px;
  height: 9px;
  width: 2px;
  background: #fff2ba;
}
.reading {
  text-shadow:
    0 1px 3px #28190b,
    0 0 6px #000;
  transition: top 0.28s;
}
.completed .work {
  pointer-events: none;
}
@container (max-height:570px) and (max-width:519px) {
  .bench-wrap {
    inset: 98px 0 74px;
  }
}
@container (max-height:570px) and (min-width:520px) {
  .bench-wrap {
    inset: 65px 0 100px;
  }
}
@container (max-height:260px) and (min-width:500px) {
  .bench {
    width: min(65cqw, 155cqh);
    min-width: 220px;
    position: relative;
  }
  .guidance {
    position: absolute;
    right: 100%;
    top: 50%;
    transform: translateY(-50%);
    max-width: calc((98cqw - 100%) / 2);
    font-size: 13px;
    flex-direction: column;
    padding: 8px 10px;
  }
  .work button span,
  .heat {
    font-size: 12px;
    padding: 4px 8px;
  }
}
@media (prefers-reduced-motion: no-preference) {
  .work.stumble {
    animation: rattle 0.2s;
  }
  @keyframes rattle {
    25% {
      transform: translateX(-4px);
    }
    75% {
      transform: translateX(4px);
    }
  }
}
@media (prefers-reduced-motion: reduce) {
  .meter i,
  .reading {
    transition: none;
  }
}
</style>
