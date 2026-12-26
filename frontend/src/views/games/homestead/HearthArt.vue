<template>
  <svg
    class="utensils"
    viewBox="0 0 480 340"
    aria-hidden="true"
    :class="{ pressed, done: phase === 'done', toss: flipping, ruined: phase === 'burn' }"
  >
    <defs>
      <linearGradient id="kiln" x2="0.9" y2="0.5">
        <stop stop-color="#542e23" />
        <stop offset=".18" stop-color="#c36530" />
        <stop offset=".48" stop-color="#e79d52" />
        <stop offset=".78" stop-color="#9d4929" />
        <stop offset="1" stop-color="#422121" />
      </linearGradient>
      <linearGradient id="jade" x2="1" y2=".12">
        <stop stop-color="#172a27" />
        <stop offset=".3" stop-color="#509282" />
        <stop offset=".7" stop-color="#265246" />
        <stop offset="1" stop-color="#132827" />
      </linearGradient>
      <linearGradient id="iron" x2=".8" y2=".85">
        <stop stop-color="#131a20" />
        <stop offset=".3" stop-color="#4f6567" />
        <stop offset=".5" stop-color="#263437" />
        <stop offset=".76" stop-color="#151b24" />
        <stop offset="1" stop-color="#ae5627" />
      </linearGradient>
      <radialGradient id="ember">
        <stop stop-color="#fff5a2" />
        <stop offset=".47" stop-color="#fc7923" />
        <stop offset="1" stop-color="#701d0d" />
      </radialGradient>
      <linearGradient id="fire" x2="0" y2="1">
        <stop stop-color="#ff7623" />
        <stop offset=".6" stop-color="#ffce46" />
        <stop offset="1" stop-color="#fffbd4" />
      </linearGradient>
      <path id="lick" d="M0 0Q-25-10-11-40Q-11-26-6-26C5-39-21-46 6-67Q-1-52 10-39Q23-9 0 0" />
      <path id="reed" d="M0 0Q-3-18 25-24Q24-2 0 0" fill="#709742" stroke="#38452b" stroke-width="2" />
    </defs>
    <g stroke="#45291d" stroke-width="4" stroke-linejoin="round">
      <path d="M56 272H424L463 330V346H17V330Z" fill="#6c3e25" />
      <path d="M56 263H424L463 330H17Z" fill="#b5753f" />
      <path d="M58 271H422M48 291H432M36 309H444M26 327H454" stroke="#e6af6b" stroke-width="3" />
      <path d="M45 301H435M51 281H429M114 318H44M380 319H443" stroke="#8d4a2d" stroke-width="3" />
    </g>
    <ellipse cx="240" cy="298" rx="191" ry="31" fill="#1e150fc9" />
    <g stroke="#40251d" stroke-width="4" stroke-linejoin="round" stroke-linecap="round">
      <g v-if="!brew">
        <path d="M108 173Q99 230 117 284Q230 326 358 285Q378 208 372 173" fill="url(#kiln)" />
        <path d="M118 282Q242 315 360 281M112 270Q247 301 363 269M108 196Q238 225 372 193" stroke="#793623" />
        <path d="M118 262Q233 293 360 261M113 211Q226 246 363 209" fill="none" stroke="#fac26d" stroke-width="3" />
        <path d="M177 295V256C183 196 292 196 301 255L300 296Z" fill="#291b1c" stroke="#834229" stroke-width="8" />
        <path d="M187 289Q178 221 239 223Q295 222 293 289" fill="url(#ember)" :style="{ opacity: strength }" />
        <g fill="#753826">
          <path d="M239 269L303 308L278 322L199 276Z" />
          <ellipse cx="291" cy="314" rx="18" ry="10" fill="#d58a48" />
          <path d="M230 274L143 300L164 324L261 286Z" />
          <ellipse cx="153" cy="311" rx="16" ry="13" fill="#d58a48" />
          <path d="M289 314l4-2M151 310l6 3M187 307l25-9M267 301l12 6" fill="none" stroke="#9e5933" />
        </g>
        <ellipse cx="240" cy="176" rx="145" ry="36" fill="#723123" />
        <ellipse cx="240" cy="173" rx="135" ry="28" fill="url(#ember)" />
        <g class="flames" stroke="none" fill="url(#fire)" :style="{ transform: 'scaleY(' + strength + ')' }">
          <use v-for="i in 11" :key="i" href="#lick" :x="108 + 22 * i" :y="180 + (i % 3) * 3" :style="{ '--delay': -0.18 * i + 's' }" />
        </g>
        <g fill="url(#fire)" stroke="none" :style="{ opacity: strength }">
          <use href="#lick" x="222" y="278" />
          <use href="#lick" x="253" y="280" />
        </g>
        <g class="pan">
          <path
            d="M94 111Q26 57 25 94Q29 122 95 125M380 112Q454 57 453 94Q451 120 380 125"
            fill="none"
            stroke="#1b2728"
            stroke-width="13"
          />
          <path d="M66 103C105 231 372 230 414 103Z" fill="url(#iron)" stroke="#161c22" />
          <path d="M110 152Q157 194 255 189" fill="none" stroke="#d88b51" stroke-width="3" />
          <ellipse cx="240" cy="102" rx="175" ry="53" fill="url(#iron)" stroke="#c5c7ac" stroke-width="6" />
          <ellipse cx="240" cy="106" rx="156" ry="45" fill="none" stroke="#131a1db0" stroke-width="2" />
          <ellipse cx="240" cy="112" rx="120" ry="29" fill="#f3a3473a" stroke="#fcdc8a7a" stroke-width="2" />
          <g v-if="stage || phase === 'done'" class="food">
            <g
              v-for="n in 34"
              :key="n"
              :transform="
                'translate(' +
                (240 + Math.sin(n * 4.23) * Math.sqrt(n) * 18) +
                ' ' +
                (107 + Math.cos(n * 4.23) * Math.sqrt(n) * 5) +
                ') rotate(' +
                (((n * 171) % 95) - 43) +
                ')'
              "
            >
              <use v-if="n % 4 === 0" href="#reed" />
              <path
                v-else
                d="M-12 5Q-16-3-8-11L12-11L14 3L4 10Z"
                :fill="n % 3 === 0 ? '#e46529' : stage === 1 ? '#ffeabc' : '#e9ad48'"
                stroke="#8c5124"
                stroke-width="2"
              />
              <path d="M-5-7h9" stroke="#fffacc" stroke-width="2" />
            </g>
          </g>
          <g class="spatula" fill="url(#kiln)" transform="rotate(-32 279 102)">
            <path d="M277 94H424Q440 101 424 110H277Z" />
            <path d="M256 84L315 93L318 109L258 124Q237 109 256 84Z" fill="#c89655" />
            <path d="M279 98h20M273 110l27-5" stroke="#995d32" stroke-width="3" />
          </g>
        </g>
        <g v-if="value > 25" fill="none" stroke="#fff8d7" stroke-width="7" class="steam">
          <path
            v-for="i in 4"
            :key="i"
            :transform="'translate(' + (112 + i * 46) + ' 90)'"
            :style="{ '--delay': -i * 0.49 + 's' }"
            d="M0 0C24-30-19-38 0-66"
          />
        </g>
      </g>
      <g v-else>
        <path d="M161 72Q176 93 131 112C74 146 99 263 151 299Q232 328 330 299C379 261 407 151 349 112Q306 93 319 72Z" fill="url(#jade)" />
        <path d="M134 121C82 142 121 198 139 180M348 121C398 142 362 199 345 180" fill="none" stroke="#b89960" stroke-width="13" />
        <path
          d="M135 124Q236 151 345 124M123 143Q229 173 358 142M137 263Q222 297 343 263M148 280Q240 309 332 280"
          stroke="#d3b367"
          fill="none"
        />
        <path d="M144 131Q240 156 339 132M147 273Q240 301 330 273" stroke="#eedfa3" stroke-width="2" fill="none" />
        <path d="M145 165Q131 202 154 244" fill="none" stroke="#bbebca55" stroke-width="10" />
        <path d="M149 63V83Q233 115 330 83V63" fill="url(#kiln)" />
        <ellipse cx="240" cy="63" rx="90" ry="24" fill="#162421" stroke="#d79850" stroke-width="9" />
        <ellipse cx="240" cy="69" rx="77" :ry="stage === 2 ? 14 : value / 8" :fill="stage ? '#df9f43' : '#63b5ae'" stroke="none" />
        <path d="M240 141L310 213L240 282L170 213Z" fill="#ad3721" stroke="#ebbf72" />
        <circle cx="240" cy="212" r="37" fill="#73271d" stroke="#da9c5e" />
        <g fill="#fdda89" stroke="none" transform="translate(239 211)">
          <path v-for="i in 5" :key="i" :transform="'rotate(' + i * 72 + ')'" d="M0-3Q-23-18-6-28Q0-32 6-28Q20-17 0-3" />
        </g>
        <g v-if="stage < 2">
          <path d="M32 9L220 36L214 56L30 31Z" fill="#9b803d" />
          <path d="M40 14L210 40M75 16L72 34M158 25L154 40" stroke="#dfc97b" />
          <path v-if="pressed" d="M210 42Q232 38 234 68" :stroke="stage ? '#ffcb71' : '#aeeddf'" stroke-width="10" fill="none" />
          <rect x="372" y="68" width="32" height="197" rx="14" fill="#263e35" stroke="#e1bb75" />
          <rect
            x="379"
            :y="256 - value * 1.79"
            width="18"
            :height="value * 1.79"
            rx="7"
            :fill="stage ? '#efb24a' : '#a2e3cd'"
            stroke="none"
          />
          <path :d="'M366 ' + (256 - low * 1.79) + 'h44M366 ' + (256 - high * 1.79) + 'h44'" stroke="#ffdb73" />
        </g>
        <g v-else>
          <g v-if="phase !== 'done'" :style="{ opacity: pressed ? 0.25 : 1 }">
            <circle
              v-for="i in 11"
              :key="i"
              :cx="176 + i * 11"
              :cy="66 - ((i * 11) % 16)"
              :r="(((i % 4) + 3) * value) / 46"
              fill="#fcdeb8"
              stroke="#c08735"
              stroke-width="2"
            />
          </g>
          <g :transform="'translate(0 ' + (phase === 'done' ? 0 : pressed ? -46 : -19) + ')'">
            <path d="M147 62Q211 21 333 59L344 96L290 85L258 98L197 84L139 93Z" fill="#bc4027" />
            <ellipse cx="240" cy="54" rx="96" ry="23" fill="url(#kiln)" />
            <ellipse cx="240" cy="49" rx="80" ry="16" fill="#d89650" />
            <path d="M154 74Q243 92 324 74" stroke="#eccc75" fill="none" stroke-width="7" />
          </g>
        </g>
      </g>
    </g>
  </svg>
</template>
<script setup>
import { computed } from 'vue'
const props = defineProps({
  brew: Boolean,
  stage: Number,
  phase: String,
  pressed: Boolean,
  value: Number,
  low: Number,
  high: Number,
  flipping: Boolean,
})
const strength = computed(() => (props.phase === 'done' ? 0.1 : Math.max(0.22, props.value / 76)))
</script>
<style scoped>
.utensils {
  width: 100%;
  height: 100%;
  filter: drop-shadow(0 6px 6px #24170460);
  overflow: visible;
}
.flames {
  transform-origin: 240px 187px;
}
.ruined .food {
  filter: brightness(0.34);
}
@media (prefers-reduced-motion: no-preference) {
  .flames use,
  .steam path {
    animation: flicker 0.39s ease-in-out infinite alternate;
    animation-delay: var(--delay);
    transform-box: fill-box;
    transform-origin: center bottom;
  }
  .steam path {
    animation-name: rise;
    animation-duration: 1.75s;
    animation-direction: normal;
  }
  .toss .food {
    animation: flip 0.5s ease;
  }
  .toss .pan {
    animation: tilt 0.5s ease;
    transform-origin: 240px 102px;
  }
  .pressed .spatula {
    animation: stir 0.6s ease infinite alternate;
  }
}
@keyframes rise {
  from {
    opacity: 0;
    transform: translateY(25px);
  }
  40% {
    opacity: 0.64;
  }
  to {
    opacity: 0;
    transform: translateY(-28px);
  }
}
@keyframes flicker {
  to {
    transform: scale(0.8, 0.65) skew(7deg);
  }
}
@keyframes tilt {
  40% {
    transform: rotate(-9deg) translateY(-12px);
  }
}
@keyframes flip {
  45% {
    transform: translate(13px, -51px);
  }
}
@keyframes stir {
  to {
    transform: translate(-57px, -12px) rotate(-23deg);
    transform-origin: 280px 100px;
  }
}
</style>
