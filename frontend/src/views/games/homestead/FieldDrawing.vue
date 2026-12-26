<template>
  <svg class="paint" viewBox="0 0 540 320" aria-hidden="true" fill="none" stroke-linecap="round" stroke-linejoin="round">
    <defs>
      <linearGradient :id="uid + '-bamboo'" x2=".28" y2="1">
        <stop stop-color="#fff5a9" />
        <stop offset=".26" stop-color="#edb65f" />
        <stop offset=".55" stop-color="#b66d32" />
        <stop offset=".8" stop-color="#ebad55" />
        <stop offset="1" stop-color="#975226" />
      </linearGradient>
      <linearGradient :id="uid + '-rock'" x2=".22" y2="1">
        <stop stop-color="#b3babe" />
        <stop offset=".36" stop-color="#869295" />
        <stop offset=".76" stop-color="#5a626b" />
        <stop offset="1" stop-color="#31383d" />
      </linearGradient>
      <pattern :id="uid + '-weave'" width="18" height="18" patternUnits="userSpaceOnUse" patternTransform="rotate(21)">
        <path fill="#af7538" d="M0 0H18V18H0Z" />
        <path fill="#d5974f" d="M0 0H8V18H0ZM8 9H18V17H8Z" />
        <path d="M0 2H17M10 1V16M0 13H7" stroke="#f6c56a" stroke-width="2.1" />
        <path d="M0 8H18M8 9V17" stroke="#94532b" stroke-width="1.3" />
      </pattern>
      <pattern :id="uid + '-meadow'" width="53" height="29" patternUnits="userSpaceOnUse">
        <path fill="#9fad53" d="M0 0H53V29H0Z" />
        <path d="M1 3H23M34 13H48M4 23H6" stroke="#ced367" stroke-width="2" opacity=".65" />
        <path d="M11 18L9 14M11 18L15 12M42 8V5" stroke="#61833f" stroke-width="1.5" />
      </pattern>
      <g :id="uid + '-stone'" stroke="#40362a" stroke-width="2">
        <path d="M-39 6L-27-23L2-36L28-20L39 5L25 18L-14 19Z" :fill="url('rock')" />
        <path d="M-39 6L-14 1L0-27L2-34L26-19L10-2L25 17L-15 17Z" fill="#676964" stroke="none" />
        <path d="M-35-1L-25-20L-3-31L-8-12Z" fill="#d5cdab" stroke="none" />
        <path d="M12-28L-4-7L5 3" stroke="#514d4d" />
        <path d="M-34-9L-22-25L-7-27M-17 1L-10-6" stroke="#739338" stroke-width="6" />
      </g>
      <g :id="uid + '-grass'" stroke="#234125" stroke-width="1.6">
        <path d="M-27 4Q-7-3 27 4" stroke="#4b672f" stroke-width="8" opacity=".45" />
        <path d="M-8 9Q-14-12-27-17Q-5-16-3-1Q-11-20 1-28Q7-18 7-5Q16-22 26-21Q14-7 12 9" fill="#82c433" />
        <path d="M-12 8L-26-6Q-10-6-4 3L0-12L4 3L17-9L11 7" fill="#d9e956" />
        <path d="M-16 12L15 8" stroke="#ffc954" stroke-width="3" />
      </g>
    </defs>

    <g v-if="state.skill === 'FORAGE'">
      <ellipse cx="270" cy="170" rx="252" ry="144" fill="#794021" stroke="#482d15" stroke-width="5" />
      <ellipse cx="270" cy="156" rx="249" ry="138" :fill="url('weave')" stroke="#794021" stroke-width="23" />
      <ellipse cx="270" cy="156" rx="249" ry="138" :stroke="url('bamboo')" stroke-width="18" />
      <ellipse cx="270" cy="156" rx="249" ry="138" stroke="#853925" stroke-width="18" stroke-dasharray="3 4 3 48" />
      <ellipse cx="270" cy="157" rx="237" ry="125" stroke="#582719" opacity=".32" stroke-width="6" />
      <g v-for="(kind, id) in state.kinds" :key="id" :transform="place(herbPoint(id))">
        <g
          :class="{ lifted: state.picked.includes(id), wrong: hit?.id === id && hit.feedback === 'mismatch' }"
          :key="hit?.id === id ? hit.turn : 0"
        >
          <ellipse cy="28" rx="48" ry="22" fill="#442414" opacity=".34" />
          <FieldSprig :kind="kind + (state.tier >= 7 ? 3 : 0)" :transform="'rotate(' + (id % 2 ? 14 : -10) + ')'" />
        </g>
      </g>
    </g>

    <g v-if="state.skill === 'STONE'">
      <ellipse cx="268" cy="248" rx="237" ry="47" fill="#1e262b" opacity=".45" />
      <path
        d="M22 215L63 103L159 36L293 19L409 46L484 94L517 219L433 272L266 298L104 281Z"
        :fill="url('rock')"
        stroke="#2b2b29"
        stroke-width="5"
      />
      <path d="M65 108L164 37L291 21L267 64L183 79L128 132Z" fill="#e2d4b8" />
      <path d="M28 211L71 107L110 197L105 278ZM112 278L139 234L251 273L266 297ZM265 295L387 219L503 158L516 217L432 270Z" fill="#343a46" />
      <path d="M278 60L294 22L411 48L475 91L375 88Z" fill="#d9cdb5" />
      <path d="M395 93L485 96L500 151L444 184Z" fill="#6e777c" />
      <path
        d="M76 107L120 133L179 78L272 62L374 88L443 189M123 191L144 239L252 270L385 216L441 190L512 220"
        stroke="#2c3435"
        stroke-width="3"
      />
      <path d="M81 107L143 111L176 76M384 213L440 188L505 152M198 248L271 261L299 242" stroke="#e8e4d7" stroke-width="3" />
      <path
        v-for="n in 37"
        :key="n"
        :transform="'translate(' + (115 + ((n * 31) % 301)) + ' ' + (88 + ((n * 57) % 124)) + ')'"
        d="M-4 3L2-3L11-4L4-1Z"
        :fill="n % 3 ? '#3e464c' : '#d3d0c0'"
        opacity=".5"
      />
      <path :d="crack" stroke="#383029" stroke-width="13" />
      <path :d="crack" :stroke="ore" stroke-width="6" />
      <path v-if="state.step" :d="opened" stroke="#1c1c23" stroke-width="16" />
      <path v-if="state.step" :d="opened" :stroke="ore" stroke-width="4" stroke-dasharray="14 12" />
      <g v-for="(pos, id) in state.vein" :key="id" :transform="place(pos)">
        <path v-if="id < state.step" d="M-25 16L-8 0L-11-9L5-15L20-10L29 13L7 9L5 18Z" fill="#242129" />
        <path
          v-if="id < state.step"
          d="M-8 2L5-13L22 7L5 12ZM-29-7L-46-21L-39-29ZM17-15L32-29L40-20Z"
          :fill="ore"
          stroke="#473225"
          stroke-width="2"
        />
        <template v-if="id === state.step">
          <circle r="35" fill="#b13d24" fill-opacity=".72" stroke="#403322" stroke-width="9" />
          <circle class="glow" r="34" stroke="#ffe7a5" stroke-width="4" />
          <path d="M0-19L13 0L0 19L-13 0Z" fill="#ffdb6f" stroke="#fff4ce" stroke-width="3" />
          <g v-if="!hit || hit.feedback !== 'cracked'">
            <g :class="{ raised: holding }">
              <g transform="translate(-8 -35)rotate(-28)">
                <path d="M0-8L28 63L20 66L-7-6Z" fill="#ba7737" stroke="#39261c" stroke-width="3" />
                <path d="M-36 17Q-26-20 16-14L38-2Q-8-9-36 17" fill="#acb6b9" stroke="#282424" stroke-width="3" />
                <path d="M-10-9L1-12L8 3L-2 7Z" fill="#e4b458" stroke="#5d351b" stroke-width="2" />
              </g>
            </g>
          </g>
        </template>
      </g>
      <g v-if="hit?.feedback === 'cracked'" :key="hit.turn" :transform="place(state.vein[hit.id])">
        <path
          v-for="n in 8"
          :key="n"
          :transform="'rotate(' + 45 * n + ')'"
          d="M0-6L-7-50L5-39Z"
          :fill="n % 2 ? ore : '#fff4cb'"
          class="spark"
        />
      </g>
    </g>

    <g v-if="state.skill === 'RANCH'">
      <path d="M20 59L85 30L456 26L514 55L530 256L487 301L64 304L12 268Z" :fill="url('meadow')" stroke="#745323" stroke-width="5" />
      <g fill="#aa6935" stroke="#563920" stroke-width="2.6">
        <path d="M25 25L512 21V36L25 41Z" />
        <path v-for="n in 8" :key="n" :transform="'translate(' + (31 + (n - 1) * 67) + ' 0)'" d="M0 54V12L8 5L16 11L17 53Z" />
      </g>
      <g v-if="state.trail.length > 1">
        <polyline :points="trail" stroke="#ffdf94" stroke-width="52" opacity=".45" />
        <polyline :points="trail" stroke="#ffefae" stroke-width="4" stroke-dasharray="4 14" />
      </g>
      <g v-for="id in state.blocks" :key="id" :transform="place(penPoint(id))">
        <ellipse rx="45" cy="16" ry="15" fill="#42562a" opacity=".65" />
        <use :href="'#' + uid + '-stone'" />
        <use :href="'#' + uid + '-stone'" transform="translate(22 11) scale(.5)" />
      </g>
      <g fill="#ac7035" stroke="#58361e" stroke-width="2.5">
        <path d="M422 117V102H508L527 119V230H420V215H510V118Z" fill="#86502a" />
        <path d="M426 96H506L529 116H423Z" :fill="url('bamboo')" />
        <path d="M419 96L430 90L438 96V136H419ZM515 100L523 95L531 100V186H515Z" />
        <path d="M424 101V125M520 109V169" stroke="#ffd187" />
      </g>
      <path d="M470 98V44" stroke="#693516" stroke-width="5" />
      <path d="M470 45Q488 37 513 49L505 58L514 65L471 71Z" fill="#be3926" stroke="#602d1c" stroke-width="2" />
      <path d="M478 58L485 52L492 58L485 65Z" fill="#ffdf70" />
      <g v-for="spot of targets" :key="'tuft' + spot.id" :transform="place(spot.at)">
        <ellipse cy="8" rx="37" ry="17" stroke="#faf6a0" stroke-width="3" class="glow" />
        <use :href="'#' + uid + '-grass'" />
      </g>
      <g class="animal" :style="{ transform: placePx(penPoint(state.position)) }">
        <ellipse rx="41" ry="8" cy="29" fill="#3b361e" opacity=".55" />
        <g :key="state.step" :class="{ hop: state.step }"><FieldCreature :tier="state.tier" :right="state.right" /></g>
      </g>
      <path d="M426 201H529V219H426Z" fill="#eda352" stroke="#523520" stroke-width="3" />
      <path
        v-for="n in 4"
        :key="n"
        :transform="'translate(' + (416 + (n - 1) * 34) + ' 191)'"
        d="M0 38V6L7 0L14 5V38Z"
        :fill="url('bamboo')"
        stroke="#4b281c"
        stroke-width="2"
      />
    </g>

    <g v-if="state.skill === 'FARM'">
      <path d="M46 90L193 33L392 32L502 82L534 243L372 301L140 301L8 244Z" fill="#644326" stroke="#45351d" stroke-width="5" />
      <path d="M47 87L191 34L391 32L501 78L522 217L369 278L138 278L18 220Z" :fill="url('meadow')" stroke="#d7c475" stroke-width="4" />
      <path d="M49 105Q33 41 181 43T398 50Q493 57 480 126L494 171L362 269H139L43 197Z" fill="#aa713d" />
      <path d="M56 255L137 292H365L452 262M182 285H278M301 285H312" stroke="#906132" stroke-width="4" />
      <path d="M91 68L182 42L336 41M175 270H282M416 83L468 103" stroke="#ecc278" stroke-width="4" />
      <use
        v-for="n in 3"
        :key="n"
        :href="'#' + uid + '-grass'"
        :transform="'translate(' + [81, 266, 464][n - 1] + ' ' + [67, 35, 74][n - 1] + ') scale(.73)'"
      />
      <path d="M70 208L146 246L289 161L422 162L484 205" stroke="#61402a" stroke-width="21" />
      <path d="M70 208L146 246L289 161L422 162L484 205" :stroke="state.watered || holding ? '#65aeb9' : '#cd944e'" stroke-width="14" />
      <g v-for="id in [0, 1, 2]" :key="id" :transform="place(plotPoint(id))">
        <ellipse rx="100" ry="55" cy="8" fill="#693e20" />
        <ellipse
          rx="98"
          ry="53"
          :fill="state.watered > id ? '#694731' : state.tilled.includes(id) ? '#be8040' : '#d29e61'"
          stroke="#945629"
          stroke-width="3"
        />
        <path
          v-for="n in 18"
          :key="n"
          :transform="'translate(' + (-66 + ((n * 31) % 140)) + ' ' + (-33 + ((n * 9) % 68)) + ')'"
          d="M-5 0L2-3L11-2L3 1Z"
          :fill="n % 3 ? '#9b6036' : '#fdd589'"
          opacity=".55"
        />
        <g v-if="!state.tilled.includes(id)">
          <path
            d="M-92-4L-45-18L-28 3L-5 5L13 43M-27 3L-37 33L-69 36M-7 5L22-24L43-31L64-41M22-24L76 9L65 32"
            stroke="#96603c"
            stroke-width="3"
          />
          <path d="M-49-33L-27-45L-11-27L-20-20ZM37 24L62 11L61 29Z" fill="#e7b679" />
        </g>
        <g v-else>
          <path
            v-for="n in 3"
            :key="n"
            :transform="'translate(' + (n - 2) * 15 + ' ' + (n * 26 - 51) + ')'"
            d="M-69 1Q-40-7 8-4L65 4"
            stroke="#734125"
            stroke-width="12"
          />
          <path
            v-for="n in 3"
            :key="'edge' + n"
            :transform="'translate(' + (n - 2) * 15 + ' ' + (n * 26 - 55) + ')'"
            d="M-68-2Q-39-10 10-7L60 0"
            stroke="#eeb763"
            stroke-width="3"
          />
        </g>
        <g v-if="state.sown.includes(id)">
          <ellipse
            v-for="n in 7"
            :key="n"
            :cx="-46 + ((n * 23) % 100)"
            :cy="-23 + (n % 3) * 26"
            rx="5"
            ry="3"
            fill="#ffe280"
            stroke="#623a1e"
            stroke-width="1.2"
          />
        </g>
        <g v-if="state.watered > id">
          <ellipse rx="96" ry="52" fill="#5eabb3" fill-opacity=".6" stroke="#bce3d6" stroke-width="3" />
          <g class="grow">
            <use
              v-for="n in 5"
              :key="n"
              :href="'#' + uid + '-grass'"
              :transform="'translate(' + (n - 3) * 34 + ' ' + (-15 + (n % 2) * 30) + ')'"
            />
          </g>
        </g>
        <g v-else-if="targets.some((spot) => spot.id === id)">
          <circle class="glow" r="27" stroke="#ffed99" fill="#764021" fill-opacity=".78" stroke-width="3" />
          <g v-if="!state.tilled.includes(id)" stroke="#452810" stroke-width="2">
            <path d="M-16-8L18 17" stroke-width="8" />
            <path d="M-16-8L18 17" stroke="#f3bd71" stroke-width="4" />
            <path d="M-17-20L-6-11L-13 9L-27 4Z" fill="#c6d6d2" />
          </g>
          <g v-else fill="#ffe37c" stroke="#663015" stroke-width="1.8">
            <ellipse cx="-8" cy="-4" rx="5" ry="10" transform="rotate(-25)" />
            <ellipse cx="8" cy="-4" rx="5" ry="10" transform="rotate(30)" />
            <ellipse cx="5" cy="10" rx="10" ry="4" />
          </g>
        </g>
      </g>
      <path d="M11 218L41 193L100 203L80 254L51 250Z" fill="#7dc7cf" stroke="#40666d" stroke-width="3" />
      <path
        v-if="state.watered || holding"
        d="M68 207Q57 170 101 150M87 220Q142 255 198 220M481 146L455 184"
        stroke="#99daea"
        stroke-width="10"
        stroke-dasharray="9 10"
        class="flow"
      />
      <g :transform="'translate(68 ' + (holding ? 188 : 205) + ')'">
        <path d="M-28 20V-18H28V20ZM-16-18V-30H16V-18Z" :fill="url('bamboo')" stroke="#5b381d" stroke-width="4" />
        <path d="M-19-9L19-9M-19 10H19" stroke="#774226" stroke-width="3" />
        <circle v-if="state.sown.length === 3 && !state.done" class="glow" r="37" stroke="#fff4bc" stroke-width="5" />
      </g>
    </g>
  </svg>
</template>

<script setup>
import { computed, useId } from 'vue'
import { herbPoint, penPoint, plotPoint } from './fieldHands'
import FieldSprig from './FieldSprig.vue'
import FieldCreature from './FieldCreature.vue'

const props = defineProps({ state: Object, targets: Array, holding: Boolean, hit: Object })
const uid = useId()
const url = (key) => 'url(#' + uid + '-' + key + ')'
const place = ([x, y]) => 'translate(' + x + ' ' + y + ')'
const placePx = ([x, y]) => 'translate(' + x + 'px,' + y + 'px)'
const trail = computed(() => props.state.trail.map((id) => penPoint(id).join(',')).join(' '))
const ore = computed(
  () => ['#ffbb57', '#d0e9fa', '#fffbd3', '#c1eff6', '#aef6b9', '#fd93c0', '#bf96f6', '#8df6f6', '#ffcc5e'][props.state.tier - 1],
)
function splitPath(points) {
  let path = 'M' + points[0].join(' ')
  for (let i = 1; i < points.length; i++) {
    const [x, y] = points[i],
      [u, v] = points[i - 1]
    path += 'L' + ((x + u) / 2 - 12) + ' ' + ((y + v) / 2 + 13) + 'l22 -19L' + x + ' ' + y
  }
  return path
}
const crack = computed(() => splitPath(props.state.vein))
const opened = computed(() => splitPath(props.state.vein.slice(0, props.state.step)))
</script>

<style scoped>
.paint {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
  pointer-events: none;
  filter: drop-shadow(1px 5px 5px #29160299);
}
.lifted {
  opacity: 0;
}
@media (prefers-reduced-motion: no-preference) {
  .lifted {
    animation: pluck 0.34s ease-out both;
  }
  .wrong {
    animation: rustle 0.28s ease-out;
  }
  .raised {
    transform: rotate(42deg) translate(15px, -15px);
    transition: transform 0.28s ease-out;
  }
  .glow {
    animation: shimmer 1.6s ease-in-out infinite;
  }
  .animal {
    transition: transform 0.21s linear;
  }
  .hop {
    animation: bound 0.22s ease-out;
  }
  .grow {
    animation: sprout 0.55s both;
    transform-origin: center;
  }
  .spark {
    animation: glint 0.35s ease-out both;
  }
  .flow {
    animation: water 0.6s linear infinite;
  }
}
@keyframes pluck {
  from {
    opacity: 1;
  }
  to {
    opacity: 0;
    transform: translateY(-42px) rotate(25deg) scale(0.74);
  }
}
@keyframes rustle {
  25% {
    transform: translateX(-11px);
  }
  75% {
    transform: translateX(7px);
  }
}
@keyframes shimmer {
  50% {
    opacity: 0.62;
  }
}
@keyframes bound {
  50% {
    transform: translateY(-15px);
  }
}
@keyframes sprout {
  from {
    transform: scale(0.25);
  }
}
@keyframes water {
  to {
    stroke-dashoffset: -38px;
  }
}
@keyframes glint {
  0% {
    opacity: 0;
  }
  32% {
    opacity: 1;
  }
  100% {
    opacity: 0;
  }
}
</style>
