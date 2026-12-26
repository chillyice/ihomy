<template>
  <svg
    class="tools"
    viewBox="0 0 660 420"
    aria-hidden="true"
    focusable="false"
    stroke="#432b1a"
    fill="none"
    stroke-width="3"
    stroke-linecap="round"
    stroke-linejoin="round"
  >
    <defs>
      <linearGradient id="ab-brass" x2="0.22" y2="1">
        <stop stop-color="#fff5a4" />
        <stop offset=".2" stop-color="#df9e42" />
        <stop offset=".48" stop-color="#ffeb91" />
        <stop offset=".8" stop-color="#bc7331" />
        <stop offset="1" stop-color="#73411b" />
      </linearGradient>
      <linearGradient id="ab-steel" x2=".28" y2="1">
        <stop stop-color="#94a7ab" />
        <stop offset=".14" stop-color="#4c575c" />
        <stop offset=".4" stop-color="#303e44" />
        <stop offset=".78" stop-color="#50626d" />
        <stop offset="1" stop-color="#17272e" />
      </linearGradient>
      <linearGradient id="ab-wood" x2=".12" y2="1">
        <stop stop-color="#ecb366" />
        <stop offset=".33" stop-color="#ba6c36" />
        <stop offset=".69" stop-color="#a55b2d" />
        <stop offset="1" stop-color="#69371d" />
      </linearGradient>
      <linearGradient id="ab-amber" x2="0" y2="1">
        <stop stop-color="#ffe2a1" />
        <stop offset=".45" stop-color="#ebad5e" />
        <stop offset="1" stop-color="#ad5f2e" />
      </linearGradient>
      <radialGradient id="ab-ember">
        <stop stop-color="#fffbd2" />
        <stop offset=".36" stop-color="#ffbb27" />
        <stop offset=".85" stop-color="#dd3d0c" />
        <stop offset="1" stop-color="#8f2413" />
      </radialGradient>
      <radialGradient id="ab-silk">
        <stop stop-color="#2b7471" />
        <stop offset=".8" stop-color="#15535d" />
        <stop offset="1" stop-color="#112f3e" />
      </radialGradient>
      <pattern id="ab-fibre" width="72" height="22" patternUnits="userSpaceOnUse">
        <path d="M0 8Q14 2 32 8T72 8M0 15Q20 21 38 15T72 15" stroke="#75391c" stroke-width="1.5" />
        <path d="M10 3L30 1M42 20L70 21" stroke="#ffedc2" stroke-width="1" />
      </pattern>
      <pattern id="ab-warp" width="7" height="7" patternUnits="userSpaceOnUse">
        <path d="M0 1H7M0 4H7M2 0V7M5 0V7" stroke-width=".8" stroke="#afd0bc" />
      </pattern>
      <g id="ab-pin">
        <circle r="7" fill="url(#ab-brass)" />
        <path d="M-3 -2L0 -4" stroke="#fff9ba" stroke-width="2" />
      </g>
      <g id="ab-plinth">
        <path d="M30 328L50 304H610L631 328L625 385Q624 396 609 396H50Q34 396 33 384Z" fill="url(#ab-wood)" />
        <path d="M30 344L45 287Q48 278 63 278H597Q613 278 615 287L631 344Q633 354 619 354H41Q29 354 30 344Z" fill="url(#ab-amber)" />
        <path d="M42 345L55 288H604L619 345Z" fill="url(#ab-fibre)" opacity=".55" />
        <path d="M42 359H620M57 387H603" stroke="#ffc37d" opacity=".8" stroke-width="2" />
        <path d="M33 353L65 353L66 395H39L33 390ZM595 354L630 353L625 390L621 395H594Z" fill="url(#ab-steel)" />
        <use href="#ab-pin" x="48" y="374" />
        <use href="#ab-pin" x="610" y="374" />
      </g>
    </defs>
    <g v-if="game.skill === 'CRAFT'">
      <use href="#ab-plinth" />
      <path d="M31 63Q31 54 42 54H619Q629 54 629 66L627 215L603 231H57L30 214Z" fill="#723c21" />
      <rect x="30" y="42" width="599" height="159" rx="14" fill="url(#ab-wood)" />
      <rect x="30" y="42" width="599" height="159" rx="14" fill="url(#ab-fibre)" opacity=".38" />
      <path d="M39 54H619M43 194H607" stroke="#ffc77b" stroke-width="3" />
      <path d="M48 43V199L68 227H85L69 198V43ZM587 43V198L570 227H590L608 198V43Z" fill="url(#ab-steel)" />
      <use href="#ab-pin" v-for="(x, i) in [58, 598]" :key="i" :x="x" y="76" />
      <use href="#ab-pin" x="58" y="167" />
      <use href="#ab-pin" x="598" y="167" />
      <g v-for="(x, i) in jointX" :key="i" :transform="'translate(' + x + ' 128)'">
        <path :d="tenons[i]" fill="#2f170d" stroke="#ffcf84" stroke-width="7" />
        <path :d="tenons[i]" fill="#35190f" stroke="#53240c" />
        <path :d="tenons[i]" fill="#1c110b" stroke="#100805" transform="translate(0 7) scale(.86)" />
        <path
          v-if="game.picked !== null && !game.joints.includes(i)"
          class="guide"
          :d="tenons[i]"
          stroke-dasharray="4 7"
          stroke-width="4"
          stroke="#ffeab0"
        />
      </g>
      <g
        v-for="(shape, i) in game.pieces"
        :key="'p' + shape"
        :transform="jointPosition(shape, i)"
        class="piece"
        :class="{ lift: game.picked === i, dragging: drag?.n === i }"
      >
        <path :d="tenons[shape]" transform="translate(0 11)" fill="#75391a" />
        <path :d="tenons[shape]" fill="url(#ab-amber)" />
        <path :d="tenons[shape]" fill="url(#ab-fibre)" opacity=".5" stroke-width="0" />
        <path :d="tenons[shape]" transform="scale(.88)" stroke="#ffdf92" stroke-width="2" />
        <path d="M-14 3Q-10 -14 10 -8C26 -4 13 13 1 11T-14 3ZM-6 2Q1 -5 5 -1T-4 5" stroke="#733d21" stroke-width="2" opacity=".68" />
        <use v-if="game.joints.includes(shape)" href="#ab-pin" />
      </g>
      <path d="M100 210L115 215H220L258 208M342 218Q450 210 530 219" stroke="#3b2411" opacity=".62" />
    </g>
    <g v-else-if="game.skill === 'SEWING'">
      <path
        d="M119 93L234 22L327 49L438 27L524 69L573 209L534 283L559 357L443 404L324 380L180 405L80 366L111 265L81 191Z"
        fill="url(#ab-silk)"
      />
      <path
        d="M105 350L184 391L324 364L441 390L538 351M108 189L132 107L235 37L326 60L431 42L511 80"
        stroke="#bce6c6"
        stroke-dasharray="4 6"
        stroke-width="2"
        opacity=".7"
      />
      <g transform="translate(76 286) rotate(12)">
        <ellipse cy="38" rx="33" ry="14" fill="url(#ab-wood)" />
        <rect x="-24" y="-40" width="48" height="82" rx="9" fill="#bb412c" />
        <path v-for="i in 12" :key="i" :d="'M-24 ' + (i * 6 - 39) + ' l48 -4'" stroke="#ffb258" stroke-width="2" />
        <ellipse cy="-44" rx="33" ry="13" fill="url(#ab-amber)" />
        <ellipse cy="-44" rx="9" ry="4" fill="#46281c" />
      </g>
      <g transform="translate(566 158) rotate(15)">
        <path d="M1 0L45 117Q15 100 0 12L-9 -52M-3 -8L-26 122Q0 109 11 -2L20 -48" fill="#cee0d9" />
        <ellipse cx="22" cy="-62" rx="14" ry="28" fill="none" stroke="#502f17" stroke-width="11" />
        <ellipse cx="-17" cy="-62" rx="14" ry="28" stroke="#502f17" stroke-width="11" />
        <ellipse cx="22" cy="-62" rx="14" ry="28" stroke="#e1ae58" stroke-width="6" />
        <ellipse cx="-17" cy="-62" rx="14" ry="28" stroke="#e1ae58" stroke-width="6" />
        <use href="#ab-pin" />
      </g>
      <circle cx="330" cy="210" r="189" fill="url(#ab-wood)" />
      <circle cx="330" cy="210" r="178" fill="url(#ab-silk)" stroke="url(#ab-brass)" stroke-width="8" />
      <circle cx="330" cy="210" r="174" fill="url(#ab-warp)" opacity=".17" />
      <circle cx="330" cy="210" r="165" stroke-dasharray="2 7" stroke="#e7c585" stroke-width="2" />
      <rect x="296" y="12" width="68" height="26" rx="6" fill="url(#ab-brass)" />
      <use href="#ab-pin" x="312" y="25" />
      <use href="#ab-pin" x="348" y="25" />
      <g v-for="(p, i) in game.holes" :key="p" :transform="'rotate(' + p * 45 + ' 330 210)'">
        <path :d="petal" fill="#0b343b" stroke="#81aea0" stroke-dasharray="5 7" />
        <g v-if="i < game.step">
          <path :d="petal" fill="#a43725" stroke="#f6c981" stroke-width="5" class="silk" />
          <path d="M330 81Q301 148 330 184Q359 149 330 81Z" stroke="#ffe899" fill="#e47736" stroke-width="2" />
          <path d="M330 91V169" stroke="#fff7b1" stroke-width="3" />
        </g>
        <circle cx="330" cy="65" r="7" fill="#102126" stroke="#ffd99b" stroke-width="2" />
      </g>
      <circle cx="330" cy="210" r="20" fill="url(#ab-brass)" />
      <circle cx="330" cy="210" r="13" fill="#cc4f24" stroke="#ffeca5" stroke-width="2" />
      <path
        v-for="k in 8"
        :key="k"
        d="M330 187Q323 177 330 166Q337 177 330 187"
        :transform="'rotate(' + (k * 45 + 22.5) + ' 330 210)'"
        stroke="#ffe5a7"
        fill="#e1ab50"
      />
      <g v-if="!game.done">
        <path :d="thread" stroke="#ffdc80" stroke-width="4" />
        <g :transform="'translate(' + needle.x + ' ' + needle.y + ')'">
          <circle class="guide" r="21" stroke="#fff3a7" stroke-width="4" fill="#fcb74c66" />
          <path d="M0 0L70 -47Q82 -53 74 -43Z" fill="#eaf3ea" stroke="#574020" stroke-width="2" />
          <path d="M68 -43L74 -47" stroke="#71523b" stroke-width="2" />
        </g>
      </g>
    </g>
    <g v-else-if="game.skill === 'SMITH'">
      <use href="#ab-plinth" />
      <path d="M27 243V127Q24 62 91 45Q155 56 160 122V243Z" fill="#99512e" />
      <path
        d="M27 224H153M29 189H153M29 154H157M30 118H155M48 75L68 93M90 50V82M130 72L117 96M36 116L57 125M145 118L158 115"
        stroke="#43281a"
        stroke-width="4"
      />
      <path d="M48 213V137Q48 91 91 86Q133 92 137 138V213Z" fill="#32251c" />
      <g class="flame" :opacity="0.32 + game.heat / 140">
        <path
          d="M56 207Q43 186 63 154Q66 185 82 164Q91 153 94 118Q122 136 106 174Q126 176 122 152Q146 186 127 207Z"
          fill="url(#ab-ember)"
          stroke="none"
        />
        <path d="M67 203Q64 180 78 175Q73 196 89 188Q102 179 94 161Q116 179 116 203Z" fill="#fff49a" stroke="none" />
      </g>
      <path d="M27 242V193H156V242Z" fill="url(#ab-steel)" />
      <g :key="'pump' + swing" :class="{ pump: swing && position === -1 }">
        <path d="M38 207L89 184L145 211L163 323H19Z" fill="#663524" />
        <path d="M29 263Q91 242 156 264M26 287Q90 270 157 289M39 234Q91 218 150 234" stroke="#281e17" stroke-width="8" />
        <path d="M29 260Q91 239 156 261M26 284Q90 267 157 286M39 231Q91 215 150 231" stroke="#c38950" />
        <path d="M20 319L161 319L155 338H26ZM31 203Q90 173 151 206L149 224Q91 205 36 221Z" fill="url(#ab-wood)" />
        <use href="#ab-pin" x="48" y="207" />
        <use href="#ab-pin" x="132" y="208" />
      </g>
      <ellipse cx="333" cy="327" rx="140" ry="17" fill="#432718" stroke="none" opacity=".58" />
      <path
        d="M158 219L474 201L496 236L472 254L430 256Q392 265 393 282Q396 295 435 301L438 327H221V301Q258 300 266 277Q266 248 225 248Q191 242 158 219Z"
        fill="url(#ab-steel)"
        stroke="#182125"
      />
      <path d="M158 219L193 199L474 199L496 224Z" fill="#9fafac" stroke="#354345" />
      <path d="M191 231L481 235M237 307H422M231 319H428M310 263Q337 281 368 264" stroke="#afa994" opacity=".68" stroke-width="3" />
      <path d="M478 299L473 222L649 222L631 321Q565 357 501 322Z" fill="url(#ab-wood)" />
      <path d="M500 240L512 326M528 242L536 331M565 244V335M600 243L593 329M629 236L619 323" />
      <path d="M489 277Q565 300 640 277M494 308Q561 332 635 307" stroke-width="11" stroke="#2b383b" />
      <path d="M489 276Q565 299 640 276M494 307Q561 331 635 306" stroke="#95a7a5" stroke-width="2" />
      <ellipse cx="561" cy="224" rx="88" ry="22" fill="url(#ab-silk)" stroke="url(#ab-brass)" stroke-width="7" />
      <path d="M499 223Q514 215 567 216M560 235Q617 234 625 222" stroke="#baeadd" />
      <g v-if="!game.done">
        <path :d="blade" stroke-width="6" stroke="#312525" fill="url(#ab-steel)" />
        <path :d="blade" fill="url(#ab-ember)" :opacity="game.heat / 100" />
        <path d="M218 218L423 218" stroke="#fff1ba" opacity=".75" />
        <g v-if="game.step < game.strikes.length">
          <circle class="guide" :cx="hammerX" cy="211" r="25" fill="#fff5aa22" stroke-width="5" stroke="#ffed92" />
          <path :transform="'translate(' + hammerX + ' 192)'" d="M-9 -24L0 -13L9 -24" stroke="#ffffc3" stroke-width="5" />
        </g>
        <circle v-else class="guide" cx="561" cy="225" r="39" stroke="#ffed92" stroke-width="5" />
        <g v-if="game.step < game.strikes.length || impact !== null" :transform="'translate(' + (impact ?? hammerX) + ' 149)'">
          <g :key="'strike' + swing" :class="{ swing: swing && position >= 0 }">
            <path d="M2 5L155 -10Q172 0 157 8L2 20Z" fill="url(#ab-wood)" />
            <path d="M67 3L72 13M82 1L87 12M97 0L102 11M113 -1L118 10M127 -3L132 9" stroke="#e4b770" stroke-width="5" />
            <path d="M-36 -14L-25 -34H14L29 -16L30 32L-39 29Z" fill="url(#ab-steel)" stroke-width="5" />
            <path d="M-36 -14H26L11 -31H-22ZM-39 20L30 22L37 31L31 37L-40 35Z" fill="#899da0" />
            <path d="M-17 0L-1 13L16 0M-25 -20L-18 -26" stroke="#d4b989" />
          </g>
          <g v-if="swing && position >= 0 && !game.hint" :key="swing" class="sparks" stroke="#ffcd55" stroke-width="6">
            <path d="M-35 48L-66 16M-24 47L-34 25M36 55L71 32M39 65L81 61" />
          </g>
        </g>
      </g>
      <g v-else>
        <path d="M553 226L519 58L551 27L587 217Z" fill="url(#ab-steel)" stroke="#cadce0" stroke-width="5" />
        <path d="M568 226L541 60" stroke="#fef8d5" stroke-width="4" />
        <g class="vapour" stroke="#fff6dc" stroke-width="12">
          <path d="M532 220Q505 200 523 175T512 129M565 225Q540 183 571 156T560 94M602 212Q578 191 607 169T602 133" />
        </g>
      </g>
    </g>
    <g v-else>
      <defs>
        <g id="ab-leaf">
          <path d="M0 0Q-16 -23 -40 -18Q-28 2 0 0M1 0Q8 -37 36 -35Q33 -10 1 0" fill="#699756" stroke="#284322" stroke-width="2" />
          <path d="M-34 -15L0 0L29 -29" stroke="#d1d875" stroke-width="2" />
        </g>
        <g id="ab-berry">
          <circle r="12" fill="#b63f21" stroke="#782810" stroke-width="2" />
          <path d="M-7 -4L-4 -7" stroke="#ffd277" stroke-width="3" />
        </g>
        <g id="ab-root">
          <ellipse rx="23" ry="10" stroke="#88572e" fill="#ffdb91" />
          <ellipse rx="12" ry="5" stroke="#d29b4a" stroke-width="2" />
        </g>
      </defs>
      <use href="#ab-plinth" />
      <path d="M255 310Q210 276 278 167L294 133H366L383 167Q448 272 405 310Z" fill="url(#ab-silk)" />
      <path d="M280 162H380L368 137H292ZM243 285Q330 301 416 285L415 299Q330 319 245 298Z" fill="url(#ab-brass)" />
      <path d="M259 254Q303 222 249 215M401 254Q355 222 411 215" stroke="#ddac5a" stroke-width="5" />
      <path d="M273 125Q330 57 387 125L381 135H278Z" fill="url(#ab-brass)" />
      <rect x="321" y="18" width="18" height="90" rx="8" fill="url(#ab-brass)" />
      <path :d="'M165 ' + (54 + tilt) + ' L495 ' + (54 - tilt)" stroke-width="14" stroke="#6c391c" />
      <path :d="'M165 ' + (51 + tilt) + ' L495 ' + (51 - tilt)" stroke-width="5" stroke="#f4c764" />
      <circle cx="330" cy="54" r="17" fill="url(#ab-brass)" />
      <use href="#ab-pin" x="330" y="54" />
      <g v-for="(x, i) in [190, 470]" :key="x" :transform="'translate(' + x + ' ' + (i === 0 ? tilt : -tilt) + ')'">
        <path d="M-81 173L0 54L81 173M0 54V176" stroke="#56371d" stroke-width="5" />
        <path d="M-81 173L0 54L81 173M0 54V176" stroke="#e6b053" stroke-width="2" />
        <use href="#ab-pin" y="54" />
        <ellipse cy="169" rx="84" ry="12" fill="#724823" />
        <path v-if="!i" d="M-44 168L-30 129H-13V110H13V129H29L45 168Z" fill="url(#ab-brass)" />
        <g
          v-else
          v-for="(part, k) of game.portions"
          :key="k"
          :transform="
            'translate(' + (-34 + (k % 4) * 22) + ' ' + (158 - 12 * Math.floor(k / 4)) + ') rotate(' + (k % 2 ? 10 : -12) + ') scale(.86)'
          "
        >
          <use :href="['#ab-leaf', '#ab-berry', '#ab-root'][part]" />
        </g>
        <path d="M-86 168Q0 184 86 168Q74 207 0 205Q-74 207 -86 168Z" fill="url(#ab-brass)" />
      </g>
      <g v-for="(x, i) in jointX" :key="x" :transform="'translate(' + x + ' 314)'">
        <ellipse cy="31" rx="76" ry="11" fill="#482713" stroke="none" opacity=".52" />
        <ellipse cy="-26" rx="70" ry="22" fill="#704737" />
        <g
          v-for="k in 9"
          :key="k"
          :transform="
            'translate(' + (((k - 1) % 3) * 36 - 36) + ' ' + (-30 - Math.floor((k - 1) / 3) * 12) + ') rotate(' + (k % 2 ? 16 : -19) + ')'
          "
        >
          <use :href="['#ab-leaf', '#ab-berry', '#ab-root'][i]" />
        </g>
        <path d="M-70 -28Q0 -11 70 -28Q61 17 26 26V33H-26V25Q-57 18 -70 -28Z" fill="#f3e5b4" />
        <path d="M-62 -14Q0 -2 62 -14M-55 -4Q0 6 55 -4M-25 24H23" stroke="#2f5668" stroke-width="4" />
        <path d="M-41 4Q-21 22 -6 6Q5 21 27 9L40 4" stroke="#2f5668" />
      </g>
      <g v-if="game.done" class="vapour" stroke="#fff6dc" stroke-width="12">
        <path d="M301 125Q281 105 297 81T280 35M365 115Q390 94 367 74T380 27" />
      </g>
    </g>
  </svg>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { balanceTilt, jointX, needlePoints, strikeX } from './artisanBench'
const props = defineProps({ game: Object, drag: Object, swing: Number, position: Number })
const tenons = [
  'M-53 -55H53L31 5H65V52H-65V5H-31Z',
  'M-39 4V-17A39 39 0 0 1 39 -17V4H62V52H-62V4Z',
  'M-23 -56H23V-27H59V14H23V52H-23V14H-59V-27H-23Z',
]
function jointPosition(shape, i) {
  if (props.game.joints.includes(shape)) return 'translate(' + jointX[shape] + ' 128)'
  if (props.drag?.n === i) return 'translate(' + props.drag.x + ' ' + props.drag.y + ')'
  return 'translate(' + jointX[i] + ' ' + (props.game.picked === i ? 282 : 301) + ')'
}
const petal = 'M330 65Q266 125 330 188Q394 125 330 65Z'
const needle = computed(() => {
  const [x, y] = needlePoints[props.game.holes[props.game.step] ?? 0]
  return { x, y }
})
const thread = computed(() => {
  const prev = needlePoints[props.game.holes[props.game.step - 1]] || [72, 268]
  const end = props.drag || needle.value
  return 'M' + prev.join(' ') + ' Q330 220 ' + end.x + ' ' + end.y
})
const hammerX = computed(() => strikeX[props.game.strikes[props.game.step]])
// 新锤点立即亮起，锤头和火星在刚刚击中的位置落下。
const impact = ref(null)
watch(
  () => props.swing,
  (_, __, cleanup) => {
    impact.value = null
    if (props.game.skill !== 'SMITH' || props.position < 0) return
    impact.value = strikeX[props.position]
    const timer = setTimeout(() => {
      impact.value = null
    }, 300)
    cleanup(() => clearTimeout(timer))
  },
)
const blade = computed(() => {
  const reach = props.game.step * 5
  return 'M' + (215 - reach) + ' 191L414 190L' + (450 + reach) + ' 206L418 228L' + (216 - reach) + ' ' + (232 - props.game.step * 2) + 'Z'
})
const tilt = computed(() => balanceTilt(props.game))
</script>
<style scoped>
.tools {
  width: 100%;
  height: 100%;
  display: block;
  overflow: visible;
  pointer-events: none;
  filter: drop-shadow(0 6px 5px #27120799);
}
.lift,
.guide {
  filter: drop-shadow(0 0 6px #ffec93);
}
@media (prefers-reduced-motion: no-preference) {
  .guide {
    animation: glow 1.1s ease-in-out infinite alternate;
  }
  .flame {
    transform-origin: 90px 205px;
    animation: dance 0.48s ease-in-out infinite alternate;
  }
  .swing {
    transform-origin: 151px 2px;
    animation: hit 0.35s ease-out;
  }
  .pump {
    transform-origin: 87px 322px;
    animation: compress 0.31s ease-out;
  }
  .sparks {
    animation: sparks 0.38s ease-out forwards;
  }
  .silk {
    animation: sew 0.3s ease-out;
  }
  .piece:not(.dragging) {
    transition: transform 0.23s ease;
  }
  .vapour {
    animation: rise 0.75s ease-out forwards;
  }
  @keyframes glow {
    from {
      opacity: 0.55;
    }
    to {
      opacity: 1;
    }
  }
  @keyframes dance {
    to {
      transform: scale(0.94, 0.8);
    }
  }
  @keyframes hit {
    0% {
      transform: rotate(21deg);
    }
    45% {
      transform: rotate(-9deg);
    }
  }
  @keyframes compress {
    50% {
      transform: scaleY(0.63);
    }
  }
  @keyframes sparks {
    0% {
      opacity: 0;
    }
    40% {
      opacity: 1;
    }
    100% {
      opacity: 0;
      transform: translateY(-42px);
    }
  }
  @keyframes sew {
    from {
      stroke-dasharray: 1 400;
    }
    to {
      stroke-dasharray: 400 400;
    }
  }
  @keyframes rise {
    from {
      opacity: 0.8;
    }
    to {
      transform: translateY(-80px);
      opacity: 0;
    }
  }
}
@media (prefers-reduced-motion: reduce) {
  .sparks {
    display: none;
  }
}
</style>
