<template>
  <svg class="homestead-character" viewBox="0 20 450 520" aria-hidden="true">
    <g fill="#e1cfaa" stroke="none">
      <circle cx="191" cy="254" r="189" opacity=".23" />
      <circle cx="191" cy="254" r="184" fill="none" stroke="#b8996d" stroke-width="1.5" opacity=".45" />
    </g>
    <ellipse cx="187" cy="524" rx="109" ry="13" fill="#806e59" opacity=".2" />
    <g :transform="joint('body', 196, 388)">
      <path
        v-if="worn.CLOAK"
        class="breathing"
        d="M165 246 Q132 253 120 334 L104 414 Q138 428 182 417 Q230 430 280 407 Q268 316 239 254Z"
        fill="#805c52"
        stroke="#503e38"
        stroke-width="4"
      />
      <path d="M135 392 L249 391 L249 408 Q198 418 132 403Z" fill="#455458" />
      <g v-for="leg in legs" :key="leg.part" :transform="joint(leg.pose, leg.x, 406)">
        <CharacterPart :name="leg.part" />
        <path v-if="worn.FEET" :d="leg.boot" fill="#835b43" stroke="#4e4138" stroke-width="3" />
      </g>
      <g class="breathing">
        <CharacterArm :worn="worn" :pose="pose" />
        <!-- Continue the cloth under the shoulder so its cut edge stays covered as the arm turns. -->
        <path d="M153 254 Q165 247 174 258 L177 280 L147 380 L133 394 L143 339Z" fill="#8d9c8a" :class="{ dyed: worn.BODY }" />
        <path d="M179 217 Q191 222 211 220 L212 244 L178 239Z" fill="#eac09b" />
        <CharacterPart name="coat" :class="{ dyed: worn.BODY }" />
        <path v-if="worn.BODY" d="M146 389 Q195 404 246 388 M151 391 l3 -7 4 9 5 -6" fill="none" stroke="#d4bf93" stroke-width="3" />
        <path v-if="worn.WAIST" d="M157 326 Q200 337 242 325 L244 346 Q196 362 153 348Z" fill="#8f694c" stroke="#574435" stroke-width="3" />
        <rect v-if="worn.WAIST" x="202" y="336" width="17" height="12" rx="2" fill="#d0af69" stroke="#79623c" stroke-width="2.5" />
        <g v-if="worn.CHARM" stroke="#66563c" stroke-width="2.5">
          <path d="M233 343 q17 16 8 30" fill="none" />
          <path d="M241 367 l7 9 -7 11 -7 -11Z" fill="#83ad9a" />
          <path d="M241 385 l-3 10 m4 -10 2 10" stroke="#af7654" />
        </g>
        <path v-if="worn.NECK" d="M172 238 Q193 267 216 244 M197 256 l6 7 -5 7 -6 -7Z" stroke="#ac8a50" stroke-width="3" fill="none" />
        <CharacterArm near :worn="worn" :pose="pose" />
        <g :transform="joint('head', 195, 226)">
          <g class="neck"><CharacterFace :appearance="appearance" :hat="!!worn.HEAD" /></g>
        </g>
      </g>
    </g>
  </svg>
</template>

<script setup>
import { computed } from 'vue'
import CharacterPart from './CharacterPart.vue'
import CharacterFace from './CharacterFace.vue'
import CharacterArm from './CharacterArm.vue'

const props = defineProps({
  tiles: { type: Array, default: () => [] },
  appearance: { type: Object, default: () => ({}) },
  pose: { type: Object, default: () => ({}) },
})
const legs = [
  { part: 'farLeg', pose: 'rightLeg', x: 222, boot: 'M197 465 L247 461 L245 493 Q268 503 265 516 Q235 526 198 519Z' },
  { part: 'nearLeg', pose: 'leftLeg', x: 162, boot: 'M127 466 L185 464 L176 496 Q184 516 176 522 Q145 529 122 519 L128 497Z' },
]
const worn = computed(() =>
  Object.fromEntries(props.tiles.filter((tile) => !tile.reserved && (tile.item || tile.tool)).map((tile) => [tile.code, tile])),
)
function joint(name, x, y) {
  const angle = props.pose[name]
  return Number.isFinite(angle) ? `rotate(${angle} ${x} ${y})` : undefined
}
</script>

<style scoped>
.homestead-character {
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
