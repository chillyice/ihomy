<template>
  <section class="practice" :data-drill="row.code" :aria-label="row.name" :style="framing">
    <img class="peak wide" :src="peaks" alt="" draggable="false" />
    <img class="peak tall" :src="portrait" alt="" draggable="false" />
    <div class="sparring">
      <PaintedActor :key="tries" :skill="drill.actor" :active="!!tries" battle class="fighter" />
      <i v-if="row.code === 'RANGED' && tries" :key="'shot' + tries" class="arrow" :class="{ miss: missed }" aria-hidden="true"></i>
      <div class="prop">
        <YardLandmark :key="hits" :code="row.code" :level="row.level" :class="{ struck: hits && !missed }" />
        <button v-if="drill.marks && !quiet && !finished" type="button" class="target" :aria-label="t(verb)" @click="measure"></button>
        <strong v-if="tries && !quiet" :key="tries" class="reaction" :class="{ miss: missed }">{{ t(feedback) }}</strong>
      </div>
    </div>

    <template v-if="!quiet">
      <div class="equipment">
        <button type="button" class="site" @click="emit('manage')">
          <span>
            <b>{{ instrument }} · {{ row.level ? t('stage', { n: row.level }) : t('preview') }}</b>
            <small v-if="row.currentBenefit">{{ row.currentBenefit }}</small>
          </span>
          <span>{{ row.phaseText || t('manage') }} ›</span>
        </button>
        <button type="button" @click="emit('visit', 'GEAR')">{{ t('gear') }} ›</button>
      </div>

      <div class="lesson">
        <div class="cue" role="status">
          <span v-if="!finished" class="score">{{ hits }} / {{ drill.moves.length }}</span>
          {{ cue }}
          <span v-if="tries && !finished" class="sr-only">{{ t(feedback) }}</span>
        </div>
        <button v-if="finished" class="action" type="button" @click="reset">{{ t('again') }}</button>
        <template v-else-if="drill.marks">
          <div class="gauge" aria-hidden="true">
            <i class="band" :style="{ left: target + '%' }"></i>
            <i ref="needle" :key="row.code === 'RANGED' ? hits : 0" class="needle" :style="{ animationDuration: drill.beat + 'ms' }"></i>
          </div>
          <button type="button" class="action" @click="measure">{{ t(verb) }}</button>
        </template>
        <template v-else-if="memorizing">
          <strong class="poem">{{ drill.moves.map((i) => t(drill.keys[i])).join(' · ') }}</strong>
          <button type="button" class="action" @click="memorizing = false">{{ t('remember') }}</button>
        </template>
        <div v-else class="forms">
          <button
            v-for="(key, i) in drill.keys"
            :key="key"
            type="button"
            :class="['seal', key, { used: row.code === 'MAGIC' && drill.moves.indexOf(i) < hits }]"
            @click="play(i)"
          >
            {{ t(key) }}
          </button>
          <button v-if="row.code === 'SPIRIT'" type="button" @click="memorizing = true">{{ t('replay') }}</button>
        </div>
        <small>{{ t('free') }}</small>
      </div>
    </template>
  </section>
</template>

<script setup>
import { computed, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import peaks from '../../../assets/games/homestead/landscape/peaks.webp'
import portrait from '../../../assets/games/homestead/landscape/peaks-portrait.webp'
import { trainingPlots, portraitPlots } from './trainingPeak'
import PaintedActor from './PaintedActor.vue'
import YardLandmark from './YardLandmark.vue'
import { practiceMessages } from './practiceMessages'
import { correctMove, startDrill } from './practiceGround'

const props = defineProps({ row: { type: Object, required: true }, skills: Array, vitals: Object, quiet: Boolean })
const emit = defineEmits(['manage', 'visit'])
const { t } = useI18n({ useScope: 'local', messages: practiceMessages })
const drill = shallowRef()
const hits = ref(0)
const tries = ref(0)
const feedback = ref('')
const missed = ref(false)
const memorizing = ref(false)
const needle = ref(null)
function reset() {
  drill.value = startDrill(props.row.code)
  hits.value = tries.value = 0
  missed.value = false
  memorizing.value = props.row.code === 'SPIRIT'
}
watch(() => props.row.code, reset, { immediate: true })
const instrument = computed(() => t('instruments.' + props.row.code + '[' + Math.max(0, props.row.level - 1) + ']'))
const target = computed(() => drill.value.moves[hits.value])
const finished = computed(() => target.value === undefined)
const verb = computed(() => {
  if (props.row.code === 'RANGED') return 'shoot'
  if (props.row.code === 'VITALITY') return 'lift'
  return hits.value % 2 ? 'breatheOut' : 'breatheIn'
})
const cue = computed(() => {
  const { code } = props.row
  const { keys, moves } = drill.value
  if (finished.value) return t('done', { n: hits.value, miss: tries.value - hits.value })
  if (code === 'SPIRIT') return t(memorizing.value ? 'SPIRIT' : 'recall')
  if (code === 'MAGIC' && hits.value) return t('next', { key: t(keys[moves[hits.value - 1]]) })
  return keys ? t(code, { key: t(keys[target.value]) }) : t(code)
})

// 横竖原画各自以器具的脚底为中心取景。靠近画幅边缘的器具需要更近的镜头。
const framing = computed(() => {
  const [x, y] = trainingPlots[props.row.code]
  const [u, v] = portraitPlots[props.row.code]
  return {
    '--wide': 'translate(-' + x + '%, -' + y + '%)',
    '--tall': 'translate(-' + u + '%, -' + v + '%)',
  }
})

function measure() {
  // 直接取画面上的指针，缩放、转屏或切到后台都无需额外的计时器。
  const bar = needle.value.parentElement.getBoundingClientRect()
  if (bar.width) play((100 * (needle.value.getBoundingClientRect().left - bar.left)) / bar.width)
}
function play(input) {
  if (finished.value) return
  const { code } = props.row
  const goal = target.value
  missed.value = !correctMove(code, goal, input)
  tries.value++
  if (!missed.value) {
    hits.value++
    feedback.value = 'hit'
  } else if (code === 'RANGED') feedback.value = input < goal ? 'early' : 'late'
  else if (code === 'VITALITY') feedback.value = input < goal ? 'lowPower' : 'highPower'
  else feedback.value = 'missed'
}
</script>

<style scoped>
.practice {
  --wide: translate(-50%, -50%);
  --tall: translate(-50%, -50%);
  position: absolute;
  inset: 0;
  overflow: hidden;
  container-type: size;
  color: #fff3d4;
  font: 600 16px/1.35 var(--hs-font);
  text-align: center;
  text-shadow: 0 1px 3px #20120b;
  isolation: isolate;
}
.peak {
  position: absolute;
  top: 54%;
  left: 50%;
  width: max(256cqw, 456cqh);
  max-width: none;
  height: auto;
  transform: var(--wide);
  pointer-events: none;
}
[data-drill='RANGED'] .wide {
  width: max(360cqw, 640cqh);
}
.peak.tall {
  display: none;
  width: max(245cqw, 103cqh);
  transform: var(--tall);
}
[data-drill='SPIRIT'] .tall,
[data-drill='MELEE'] .tall {
  width: max(340cqw, 110cqh);
}
.sparring {
  position: absolute;
  left: 50%;
  bottom: 42%;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  width: min(81cqw, 92cqh);
  transform: translateX(-50%);
}
.fighter,
.prop {
  flex: none;
  width: 43%;
  position: relative;
  filter: drop-shadow(2px 6px 3px #32170380);
}
.fighter {
  margin-bottom: -2%;
}
.prop {
  width: 53%;
}
.prop:before,
.fighter:before {
  content: '';
  position: absolute;
  inset: 91% 14% 0;
  background: #29130885;
  border-radius: 50%;
  filter: blur(6px);
}
.equipment,
.lesson {
  position: absolute;
  display: flex;
  align-items: center;
  justify-content: center;
  transform: translate(-50%, -50%);
  left: 50%;
  padding: 8px 26px;
  max-width: calc(100% - 24px);
  width: max-content;
  isolation: isolate;
}
.equipment {
  top: max(13%, 70px);
}
.lesson {
  top: 70%;
  flex-direction: column;
  gap: 5px;
  min-width: min(400px, 85cqw);
  padding-block: 14px;
}
.equipment:before,
.lesson:before {
  content: '';
  position: absolute;
  inset: -6px -22px;
  background: #142e2bea;
  mask: var(--hs-ink-ribbon);
  z-index: -1;
}
.practice button {
  position: relative;
  cursor: pointer;
  min-width: 44px;
  min-height: 44px;
  padding: 4px 11px;
  border: none;
  background: transparent;
  color: #ffe4a0;
  font: inherit;
  text-shadow: inherit;
}
.practice button:is(:hover, :focus-visible) {
  color: white;
  filter: brightness(1.25);
}
.practice button:focus-visible {
  outline: 2px solid #fff3bc;
  outline-offset: 2px;
}
.practice button.target {
  position: absolute;
  inset: 5% 15% 0;
  width: 70%;
  height: 95%;
  border-radius: 50%;
}
.prop:has(.target:hover) {
  filter: brightness(1.13) drop-shadow(2px 6px 3px #32170380);
}
.site {
  display: flex;
  align-items: center;
  gap: 12px;
}
.site > :first-child {
  text-align: start;
  color: #fff5d5;
}
.site small {
  display: block;
  color: #cbe8c6;
}
.lesson small {
  font-size: 13px;
  color: #eee5c6;
}
.score {
  color: #ffd584;
  margin-right: 8px;
  font-variant-numeric: tabular-nums;
}
.cue {
  font-size: clamp(16px, 1.5cqw, 22px);
}
.poem {
  font-size: 18px;
}
.gauge {
  position: relative;
  width: 88%;
  height: 12px;
  margin: 8px auto;
  background: #070f0ebb;
  box-shadow: inset 0 0 0 1px #e2ca9366;
  border-radius: 8px;
}
.band {
  position: absolute;
  top: 0;
  width: 20%;
  height: 100%;
  transform: translateX(-50%);
  background: #e7ae4b;
  border: 1px solid #fff0b7;
  border-radius: 8px;
}
[data-drill='RANGED'] .band {
  border-radius: 50%;
  height: 195%;
  top: -50%;
  box-shadow: inset 0 0 0 4px #a23918;
}
.needle {
  position: absolute;
  left: 0;
  top: -6px;
  bottom: -6px;
  width: 100%;
  pointer-events: none;
  animation: aim linear alternate infinite;
}
.needle:after {
  content: '';
  display: block;
  width: 4px;
  margin-left: -2px;
  height: 100%;
  background: white;
  box-shadow: 0 0 4px #362211;
  border-radius: 8px;
}
@keyframes aim {
  to {
    transform: translateX(100%);
  }
}
.practice button.action,
.practice button.seal {
  min-width: 52px;
  color: #fff7ce;
  isolation: isolate;
  font-size: 18px;
}
.practice button:is(.action, .seal):before {
  content: '';
  position: absolute;
  inset: 0;
  z-index: -1;
  background: var(--pigment, #a43523);
  mask: var(--hs-ink-spot);
}
.practice button.action {
  min-width: 118px;
  padding: 4px 24px;
}
.practice button.action:before {
  mask: var(--hs-ink-ribbon);
}
.forms {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 3px;
  padding-block: 5px;
}
.practice .seal.wood {
  --pigment: #256641;
}
.practice .seal.earth {
  --pigment: #8f5b22;
}
.practice .seal.metal {
  --pigment: #635959;
}
.practice .seal.water {
  --pigment: #225072;
}
.practice .seal.used {
  opacity: 0.6;
}
.reaction {
  position: absolute;
  top: 16%;
  right: 6%;
  color: #fff3ae;
  text-shadow:
    0 1px 6px #160903,
    0 0 3px #160903;
  font-size: clamp(22px, 3cqw, 42px);
}
.reaction.miss {
  color: #fff3df;
}
.sr-only {
  position: absolute;
  clip-path: inset(50%);
}
@media (prefers-reduced-motion: no-preference) {
  .arrow {
    position: absolute;
    top: 13%;
    left: 34%;
    width: 15%;
    height: 10px;
    background: linear-gradient(90deg, #823822, #fad78e, #fff4d8);
    clip-path: polygon(0 10%, 12% 35%, 86% 35%, 85% 0, 100% 50%, 85% 100%, 86% 65%, 12% 65%, 0 90%, 2% 50%);
    animation: shoot 0.18s 0.4s both linear;
    pointer-events: none;
  }
  .arrow.miss {
    top: -6%;
  }
  [data-drill='RANGED'] :is(.reaction, .struck) {
    animation-delay: 0.56s;
  }
  .reaction {
    animation: feedback 1.2s both;
  }
  .struck {
    animation: hit 0.36s ease-out;
  }
  [data-drill='VITALITY'] .struck {
    animation: lift 0.8s ease-in-out;
  }
}
@keyframes shoot {
  0%,
  100% {
    opacity: 0;
  }
  5%,
  95% {
    opacity: 1;
  }
  100% {
    transform: translateX(180%);
  }
}
@keyframes feedback {
  0% {
    opacity: 0;
    transform: translateY(15px);
  }
  20%,
  76% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translateY(-30px);
  }
}
@keyframes hit {
  30% {
    transform: rotate(4deg) translateX(3%);
    filter: brightness(1.5);
  }
}
@keyframes lift {
  45% {
    transform: translateY(-30%);
  }
}
@media (prefers-reduced-motion: reduce) {
  .needle {
    animation-timing-function: steps(10);
  }
}
@container (aspect-ratio < 1) {
  .peak.wide {
    display: none;
  }
  .peak.tall {
    display: block;
  }
  .sparring {
    width: 105cqw;
  }
  .equipment {
    top: max(23%, 118px);
  }
  .lesson {
    max-width: calc(100% - 20px);
    min-width: 0;
    width: 94%;
    padding-inline: 8px;
  }
}
@container (max-width: 580px) {
  .practice button,
  .practice button.seal {
    font-size: 14px;
    padding: 4px;
    min-width: 44px;
  }
  .equipment {
    padding-inline: 6px;
  }
  .site {
    gap: 6px;
  }
  .site > :last-child {
    min-width: 48px;
  }
  .lesson small {
    font-size: 12px;
  }
}
@container (max-height: 675px) {
  .sparring {
    width: min(99cqw, 71cqh);
    bottom: max(43%, 272px);
  }
  .equipment {
    top: 104px;
  }
  .lesson {
    top: calc(100% - 195px);
    gap: 2px;
    padding-block: 6px;
  }
}
@container (min-height: 501px) and (max-height: 575px) {
  .sparring {
    width: 50cqh;
    bottom: 262px;
  }
  .peak {
    top: 45%;
  }
}
@container (max-height: 500px) {
  .equipment {
    top: 34%;
    left: 25%;
    max-width: 48%;
    padding: 3px;
  }
  .sparring {
    left: 26%;
    bottom: 28%;
    width: min(47cqw, 68cqh);
  }
  .lesson {
    top: 48%;
    left: 74%;
    max-width: 47%;
    min-width: 0;
    padding: 6px;
  }
  .practice button,
  .practice button.seal {
    min-width: 44px;
    padding-inline: 5px;
    font-size: 14px;
  }
  .cue {
    font-size: 15px;
  }
}
</style>
