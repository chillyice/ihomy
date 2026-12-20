<template>
  <svg
    ref="stage"
    class="homestead-character"
    :viewBox="
      portrait
        ? '104 43 171 201'
        : attack
          ? '-28 -12 655 555'
          : workSkill === 'WOOD'
            ? '-32 -12 627 555'
            : workSkill
              ? '-46 -12 580 555'
              : '0 20 450 520'
    "
    :class="{ 'in-action': clip, 'motion-paused': paused, articulated: advanced }"
    :style="{ '--action-period': duration + 'ms', '--action-repeat': repeat ? 'infinite' : 1 }"
    aria-hidden="true"
  >
    <g fill="#e1cfaa" stroke="none">
      <circle cx="191" cy="254" r="189" opacity=".23" />
      <circle cx="191" cy="254" r="184" fill="none" stroke="#b8996d" stroke-width="1.5" opacity=".45" />
    </g>
    <ellipse cx="187" cy="524" rx="109" ry="13" fill="#806e59" opacity=".2" />
    <g>
      <WorkImpactScene v-if="workImpactPoints[workSkill]" :skill="workSkill" :point="workImpactPoints[workSkill]" :active="!!clip" />
      <WorkActivityScene v-else-if="workSkill && clip?.handX" :skill="workSkill" />
      <CharacterBow v-if="activeBow" :tile="attackTile" />
      <g data-rig="weight">
        <g :transform="joint('body', 196, 388)">
          <g :transform="bodyWidth">
            <path
              v-if="worn.CLOAK"
              data-rig="torso"
              class="breathing action-joint"
              :style="jointMotion(clip, 'torso')"
              d="M165 246 Q132 253 120 334 L104 414 Q138 428 182 417 Q230 430 280 407 Q268 316 239 254Z"
              fill="#805c52"
              stroke="#503e38"
              stroke-width="4"
            />
            <path d="M139 382 Q191 369 244 382 L246 414 Q226 428 199 424 Q168 427 133 415Z" fill="#455458" />
            <g v-for="leg in legs" :key="leg.part" :transform="joint(leg.pose, leg.x, 406)">
              <g :data-rig="leg.part === 'nearLeg' ? 'frontLeg' : 'backLeg'" :style="{ transformOrigin: leg.x + 'px 406px' }">
                <ellipse :cx="leg.x" cy="404" :rx="leg.part === 'nearLeg' ? 30 : 26" ry="25" fill="#48585c" />
                <CharacterPart :name="leg.part" />
                <path v-if="worn.FEET" :d="leg.boot" fill="#835b43" stroke="#4e4138" stroke-width="3" />
              </g>
            </g>
          </g>
          <g data-rig="torso" class="breathing action-joint" :style="jointMotion(clip, 'torso')">
            <CharacterArm :worn="worn" :pose="pose" :clip="clip" :off-active="offActive" :paired="paired" :draw-bow="activeBow" />
            <g :transform="bodyWidth">
              <!-- Continue the cloth under the shoulder so its cut edge stays covered as the arm turns. -->
              <path
                d="M181 226 Q162 229 149 250 Q143 269 149 293 L151 323 Q148 354 133 391 Q156 405 194 406 Q226 407 253 396 Q246 364 244 336 Q252 293 243 263 Q239 246 216 234Z"
                fill="#91a08e"
                stroke="#514b40"
                stroke-width="3"
                :class="{ dyed: worn.BODY }"
              />
              <path d="M179 217 Q191 222 211 220 L212 244 L178 239Z" fill="#eac09b" />
              <CharacterPart name="coat" :class="{ dyed: worn.BODY }" />
              <CharacterVestment v-if="worn.BODY?.artCode?.startsWith('AR_')" :code="worn.BODY.artCode" />
              <path
                v-if="look.gender === 'female'"
                d="M157 344 Q193 353 237 341 M235 345 Q249 366 231 383 L236 364 L228 353Z"
                fill="#98755c"
                stroke="#675040"
                stroke-width="2.5"
              />
              <path v-if="worn.BODY" d="M146 389 Q195 404 246 388 M151 391 l3 -7 4 9 5 -6" fill="none" stroke="#d4bf93" stroke-width="3" />
              <path
                v-if="worn.WAIST"
                d="M157 326 Q200 337 242 325 L244 346 Q196 362 153 348Z"
                fill="#8f694c"
                stroke="#574435"
                stroke-width="3"
              />
              <rect v-if="worn.WAIST" x="202" y="336" width="17" height="12" rx="2" fill="#d0af69" stroke="#79623c" stroke-width="2.5" />
              <g v-if="worn.CHARM" stroke="#66563c" stroke-width="2.5">
                <path d="M233 343 q17 16 8 30" fill="none" />
                <path d="M241 367 l7 9 -7 11 -7 -11Z" fill="#83ad9a" />
                <path d="M241 385 l-3 10 m4 -10 2 10" stroke="#af7654" />
              </g>
              <path
                v-if="worn.NECK"
                d="M172 238 Q193 267 216 244 M197 256 l6 7 -5 7 -6 -7Z"
                stroke="#ac8a50"
                stroke-width="3"
                fill="none"
              />
            </g>
            <CharacterArm near :worn="worn" :pose="pose" :clip="clip" :off-active="offActive" :paired="paired" :draw-bow="activeBow" />
            <g :transform="joint('head', 195, 226)">
              <g class="neck" data-rig="neck">
                <g :transform="faceFrame"><CharacterFace :appearance="look" :hat="!portrait && !!worn.HEAD" /></g>
              </g>
            </g>
          </g>
        </g>
      </g>
      <g v-if="clip?.thread" fill="none" stroke-linecap="round">
        <path
          data-rig="thread"
          d="M0 0 H100"
          vector-effect="non-scaling-stroke"
          :stroke="workSkill === 'FISHING' ? '#6d654f' : '#b14d42'"
        />
        <g v-if="workSkill === 'FISHING'" data-rig="marker" stroke="#674638" stroke-width="2.5">
          <ellipse rx="7" ry="15" fill="#fff1d2" />
          <path d="M-7 0 A7 15 0 0 1 7 0Z" fill="#df6145" />
          <path d="M0 -15 V-20 M0 15 v7 q0 9 -7 0" />
        </g>
      </g>
      <CharacterRelease
        v-if="attack && clip && clip.release !== false && !activeBow"
        :attack="attack"
        :clip="clip"
        :near-lead="offActive"
        :tile="attackTile"
      />
    </g>
  </svg>
</template>

<script setup>
import { computed, inject, onMounted, onBeforeUnmount, ref, toRaw, watch } from 'vue'
import { armedGesture } from './characterCombatActions'
import { actionFrames, articulated } from './characterRig'
import { characterKey } from './characterProfile'
import WorkImpactScene from './WorkImpactScene.vue'
import WorkActivityScene from './WorkActivityScene.vue'
import { idleEquipped, idleGesture, jointMotion, workImpactPoints } from './characterActions'
import CharacterPart from './CharacterPart.vue'
import CharacterFace from './CharacterFace.vue'
import CharacterBow from './CharacterBow.vue'
import CharacterRelease from './CharacterRelease.vue'
import CharacterArm from './CharacterArm.vue'
import CharacterVestment from './CharacterVestment.vue'

const props = defineProps({
  tiles: Array,
  portrait: Boolean,
  clip: Object,
  paused: Boolean,
  repeat: Boolean,
  duration: { type: Number, default: 900 },
  workSkill: String,
  attack: String,
  appearance: Object,
  pose: { type: Object, default: () => ({}) },
})
const shared = inject(characterKey, null)
const look = computed(() => props.appearance ?? shared?.appearance.value ?? {})
// Narrow the drawing around its center. The arm rig, held items and work site share an unscaled coordinate system.
const bodyWidth = computed(() => (look.value.gender === 'female' ? 'translate(12 0) scale(.94 1)' : undefined))
const faceFrame = computed(() => {
  const scale = { oval: 0.94, roundFace: 1.06 }[look.value.shape] || 1
  return `${bodyWidth.value ?? ''} translate(${195 * (1 - scale)} 0) scale(${scale} 1)`.trim()
})
const legs = [
  { part: 'farLeg', pose: 'rightLeg', x: 222, boot: 'M197 465 L247 461 L245 493 Q268 503 265 516 Q235 526 198 519Z' },
  { part: 'nearLeg', pose: 'leftLeg', x: 162, boot: 'M127 466 L185 464 L176 496 Q184 516 176 522 Q145 529 122 519 L128 497Z' },
]
const worn = computed(() => {
  const tiles = props.tiles ?? shared?.tiles.value ?? []
  const result = Object.fromEntries(tiles.filter((tile) => !tile.reserved && (tile.item || tile.tool)).map((tile) => [tile.code, tile]))
  if (props.workSkill) {
    // The activity illustration shows the tool used for the job, including the basic unowned tool.
    result.WEAPON = { tool: true, workSkill: props.workSkill }
    if (props.clip?.supportTool) result.OFF_HAND = { tool: true, workSkill: props.clip.supportTool }
    else delete result.OFF_HAND
  } else if (props.attack) {
    const slot = result.OFF_HAND?.active ? 'OFF_HAND' : 'WEAPON'
    if (result[slot]) result[slot] = { ...result[slot], attackType: props.attack }
  }
  return result
})
const offActive = computed(() => !!worn.value.OFF_HAND?.active && !props.workSkill)
const attackTile = computed(() => worn.value[offActive.value ? 'OFF_HAND' : 'WEAPON'])
const clip = computed(() => armedGesture(attackTile.value?.artCode, toRaw(props.clip)))
const activeBow = computed(
  () =>
    !!props.clip &&
    props.clip.release !== false &&
    props.attack === 'BOW' &&
    !!attackTile.value &&
    !worn.value[offActive.value ? 'WEAPON' : 'OFF_HAND'],
)
const paired = computed(() => !!clip.value?.supportGrip && !offActive.value && !worn.value.OFF_HAND)
const idle = computed(() => !props.clip && !props.attack && !props.workSkill && !props.portrait && !Object.keys(props.pose).length)
const motion = computed(() => {
  if (!idle.value) return clip.value
  return worn.value.WEAPON || worn.value.OFF_HAND ? idleEquipped : idleGesture
})
const advanced = computed(() => !!articulated(motion.value))
const stage = ref(null)
let stopMotion, stopPause, preference
const reduce = ref(false)
const updateMotionPreference = () => {
  reduce.value = preference.matches
}
let jointAnimations = []
onMounted(() => {
  preference = window.matchMedia('(prefers-reduced-motion: reduce)')
  updateMotionPreference()
  preference.addEventListener('change', updateMotionPreference)
  stopMotion = watch(
    [
      advanced,
      motion,
      () => props.duration,
      () => props.repeat,
      paired,
      activeBow,
      offActive,
      reduce,
      () => Object.keys(worn.value).sort().join(','),
    ],
    (_, __, cleanup) => {
      if (!advanced.value) return
      const frames = actionFrames(motion.value, offActive.value, paired.value, activeBow.value)
      const nodes = stage.value.querySelectorAll('[data-rig]')
      const animations = []
      for (const node of nodes) {
        const channel = node.dataset.rig
        if (!frames[0].transforms[channel]) continue
        const still = frames[0].transforms[channel]
        if (reduce.value || frames.every(({ transforms }) => transforms[channel] === still)) {
          node.style.transform = reduce.value && motion.value.end ? frames.at(-1).transforms[channel] : still
          continue
        }
        const animation = node.animate(
          frames.map(({ offset, transforms }) => ({ offset, transform: transforms[channel] })),
          { duration: idle.value ? 14200 : props.duration, iterations: idle.value || props.repeat ? Infinity : 1, fill: 'both' },
        )
        animations.push(animation)
      }
      // Synchronize particles/projectiles already animated by CSS to the same contact frame.
      const effects = stage.value
        .getAnimations({ subtree: true })
        .filter((a) => a.effect.target?.matches('.fragment,.release-effect,.working-canopy,.work-fx'))
      jointAnimations = [...animations, ...effects]
      for (const anim of jointAnimations) {
        if (props.paused) {
          anim.pause()
          anim.currentTime = 0
        } else anim.startTime = document.timeline.currentTime
      }
      cleanup(() => {
        for (const a of animations) a.cancel()
        for (const node of nodes) node.style.removeProperty('transform')
        jointAnimations = []
      })
    },
    { immediate: true, flush: 'post' },
  )
  stopPause = watch(
    () => props.paused,
    (paused) => {
      for (const a of jointAnimations) {
        if (paused) a.pause()
        else a.play()
      }
    },
    { flush: 'post' },
  )
})
onBeforeUnmount(() => {
  stopMotion?.()
  stopPause?.()
  preference?.removeEventListener('change', updateMotionPreference)
})
function joint(name, x, y) {
  const angle = props.pose[name]
  return Number.isFinite(angle) ? `rotate(${angle} ${x} ${y})` : undefined
}
</script>

<style scoped>
.homestead-character {
  --action-period: 900ms;
  --action-repeat: 1;
  --ready: 0deg;
  --contact: 0deg;
  display: block;
  justify-self: center;
  width: min(100%, 172px);
  height: auto;
  overflow: hidden;
}
.dyed {
  filter: sepia(0.22) hue-rotate(95deg) saturate(0.8);
}
@media (prefers-reduced-motion: no-preference) {
  .breathing {
    transform-box: view-box;
    transform-origin: 196px 388px;
    animation: torso-breath 4.4s ease-in-out infinite;
  }
  .neck {
    transform-box: view-box;
    transform-origin: 195px 226px;
    animation: neck-breath 4.4s 0.1s ease-in-out infinite;
  }
}
@media (prefers-reduced-motion: no-preference) {
  .in-action:not(.articulated) :deep(.action-joint) {
    animation: character-action var(--action-period) ease-in-out var(--action-repeat) both;
  }
  .motion-paused :deep(*) {
    animation-play-state: paused !important;
  }
}
.articulated :deep([data-rig]) {
  animation-name: none;
  transform-box: view-box;
}
[data-rig='torso'] {
  transform-origin: 196px 388px;
}
[data-rig='neck'] {
  transform-origin: 195px 226px;
}
@keyframes character-action {
  0%,
  100% {
    transform: rotate(0deg);
  }
  32% {
    transform: rotate(var(--ready));
  }
  58% {
    transform: rotate(var(--contact));
  }
}
@keyframes torso-breath {
  0%,
  100% {
    transform: none;
  }
  42% {
    transform: translateY(-1.6px) rotate(0.45deg);
  }
}
@keyframes neck-breath {
  0%,
  100% {
    transform: none;
  }
  42% {
    transform: rotate(-0.8deg);
  }
}
</style>
