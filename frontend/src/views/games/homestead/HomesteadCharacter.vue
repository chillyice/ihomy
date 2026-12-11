<template>
  <svg
    class="homestead-character"
    :viewBox="portrait ? '104 43 171 201' : attack ? '-28 -12 655 555' : workSkill ? '-46 -12 580 555' : '0 20 450 520'"
    :class="{ 'in-action': clip, 'motion-paused': paused }"
    :style="{ '--action-period': duration + 'ms', '--action-repeat': repeat ? 'infinite' : 1 }"
    aria-hidden="true"
  >
    <g fill="#e1cfaa" stroke="none">
      <circle cx="191" cy="254" r="189" opacity=".23" />
      <circle cx="191" cy="254" r="184" fill="none" stroke="#b8996d" stroke-width="1.5" opacity=".45" />
    </g>
    <ellipse cx="187" cy="524" rx="109" ry="13" fill="#806e59" opacity=".2" />
    <g :transform="look.gender === 'female' ? 'translate(12 0) scale(.94 1)' : undefined">
      <WorkImpactScene v-if="workImpactPoints[workSkill]" :skill="workSkill" :point="workImpactPoints[workSkill]" :active="!!clip" />
      <g :transform="joint('body', 196, 388)">
        <path
          v-if="worn.CLOAK"
          class="breathing action-joint"
          :style="jointMotion(clip, 'torso')"
          d="M165 246 Q132 253 120 334 L104 414 Q138 428 182 417 Q230 430 280 407 Q268 316 239 254Z"
          fill="#805c52"
          stroke="#503e38"
          stroke-width="4"
        />
        <path d="M139 382 Q191 369 244 382 L246 414 Q226 428 199 424 Q168 427 133 415Z" fill="#455458" />
        <g v-for="leg in legs" :key="leg.part" :transform="joint(leg.pose, leg.x, 406)">
          <ellipse :cx="leg.x" cy="404" :rx="leg.part === 'nearLeg' ? 30 : 26" ry="25" fill="#48585c" />
          <CharacterPart :name="leg.part" />
          <path v-if="worn.FEET" :d="leg.boot" fill="#835b43" stroke="#4e4138" stroke-width="3" />
        </g>
        <g class="breathing action-joint" :style="jointMotion(clip, 'torso')">
          <CharacterArm :worn="worn" :pose="pose" :clip="clip" :off-active="offActive" />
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
          <path v-if="worn.NECK" d="M172 238 Q193 267 216 244 M197 256 l6 7 -5 7 -6 -7Z" stroke="#ac8a50" stroke-width="3" fill="none" />
          <CharacterArm near :worn="worn" :pose="pose" :clip="clip" :off-active="offActive" />
          <g :transform="joint('head', 195, 226)">
            <g class="neck">
              <g :transform="faceFrame"><CharacterFace :appearance="look" :hat="!portrait && !!worn.HEAD" /></g>
            </g>
          </g>
        </g>
      </g>
    </g>
    <g v-if="clip && attack && (bolts[attack] || elements[attack])" class="release" aria-hidden="true">
      <path v-if="bolts[attack]" :d="bolts[attack]" stroke="#805e42" fill="#bd9865" stroke-width="3" />
      <g v-else :fill="elements[attack].color" stroke="#fff1d2" stroke-width="2">
        <path :d="elements[attack].path" />
      </g>
    </g>
  </svg>
</template>

<script setup>
import { computed, inject } from 'vue'
import { characterKey } from './characterProfile'
import WorkImpactScene from './WorkImpactScene.vue'
import { jointMotion, workImpactPoints } from './characterActions'
import CharacterPart from './CharacterPart.vue'
import CharacterFace from './CharacterFace.vue'
import CharacterArm from './CharacterArm.vue'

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
const bolts = {
  BOW: 'M317 280 l51 -5 -8 -4 15 3 -12 7 5 -6',
  CROSSBOW: 'M328 280 l36 -2 -5 -3 13 3 -10 6 3 -5',
  THROW: 'M341 273 l12 4 9 -5 -5 11 4 8 -11 -4 -9 5 4 -11Z',
}
const elements = {
  METAL: { color: '#c6b367', path: 'M339 272 l25 -8 -16 22Z' },
  WOOD: { color: '#81ab75', path: 'M338 285 Q336 264 363 263 Q361 282 338 285Z' },
  WATER: { color: '#74b6ce', path: 'M355 263 Q360 282 347 284 Q332 280 355 263Z' },
  FIRE: { color: '#dc8b55', path: 'M339 283 Q335 273 350 261 L349 271 L359 263 Q365 284 339 283Z' },
  EARTH: { color: '#b7986d', path: 'M339 280 l4 -13 14 -3 9 10 -7 10Z' },
}
const look = computed(() => props.appearance ?? shared?.appearance.value ?? {})
const faceFrame = computed(() => {
  const scale = { oval: 0.94, roundFace: 1.06 }[look.value.shape] || 1
  return `translate(${195 * (1 - scale)} 0) scale(${scale} 1)`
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
    delete result.OFF_HAND
  } else if (props.attack) {
    const slot = result.OFF_HAND?.active ? 'OFF_HAND' : 'WEAPON'
    if (result[slot]) result[slot] = { ...result[slot], attackType: props.attack }
  }
  return result
})
const offActive = computed(() => !!worn.value.OFF_HAND?.active && !props.workSkill)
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
  .in-action :deep(.action-joint) {
    animation: character-action var(--action-period) ease-in-out var(--action-repeat) both;
  }
  .motion-paused :deep(*) {
    animation-play-state: paused !important;
  }
}
.release {
  opacity: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .in-action .release {
    animation: release var(--action-period) linear var(--action-repeat) both;
  }
  .motion-paused .release {
    animation-play-state: paused;
  }
}
@keyframes release {
  0%,
  48% {
    opacity: 0;
    transform: translateX(-10px);
  }
  54% {
    opacity: 1;
    transform: translateX(0);
  }
  82%,
  100% {
    opacity: 0;
    transform: translateX(116px);
  }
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
