<template>
  <svg
    class="combat-cue"
    viewBox="-28 -12 655 555"
    aria-hidden="true"
    :style="{ '--period': motion.duration + 'ms', '--running': paused ? 'paused' : 'running' }"
    fill="none"
    stroke="currentColor"
    stroke-width="8"
    stroke-linejoin="round"
    stroke-linecap="round"
  >
    <g v-if="motion.name === 'GATHER'" :transform="anchor" class="sky">
      <g class="converge">
        <circle r="49" stroke-dasharray="54 23" />
        <path d="M-21 0 0 -21 21 0 0 21Z" fill="currentColor" />
      </g>
    </g>
    <g v-else-if="motion.name === 'SPELL' || motion.name === 'EMBER'" :transform="anchor" class="flame">
      <g class="release">
        <path d="M-26 0 -8 -9 0 -27 9 -9 27 0 9 10 0 27 -9 9Z" fill="currentColor" />
        <path d="M-68 -26 -45 -19M-85 0H-51M-69 27 -46 20" />
      </g>
    </g>
    <g v-else-if="motion.name === 'HEAL' || motion.name === 'FOCUS'" :class="motion.name === 'HEAL' ? 'leaf' : 'sky'">
      <g class="rise">
        <path v-if="motion.name === 'HEAL'" d="M267 280H288V258H311V280H333V303H311V325H288V303H267Z" fill="currentColor" />
        <path v-else d="M271 309Q253 283 290 238Q326 279 310 304Q299 322 271 309Z" fill="currentColor" />
        <path d="M110 316V347M95 331H125M356 359V380M346 370H367" />
        <ellipse cx="187" cy="480" rx="119" ry="31" stroke-dasharray="115 36" />
      </g>
    </g>
    <g v-else-if="motion.name === 'GUARD' || motion.name === 'COUNTER'" :transform="anchor" class="sky">
      <g class="parry">
        <path d="M-25 -70 Q78 -26 39 60 Q18 93 -27 110" stroke-width="15" />
        <path d="M2 -91 Q117 -30 62 76" />
        <path d="M81 -54 108 -84M102 -23 137 -30M103 11 133 24" />
      </g>
    </g>
    <g v-else-if="motion.name === 'DODGE' || motion.name === 'GALE'" class="wind">
      <path class="slip" d="M277 215Q367 206 440 171M266 253Q379 253 477 219M282 282Q369 293 424 275" />
    </g>
    <g v-else-if="motion.name === 'STAGGER' || motion.name === 'HIT'" class="flame">
      <path class="impact" d="M274 222 293 185M297 240 349 221M297 264 335 271" />
    </g>
    <g v-else-if="motion.name === 'VICTORY'" class="gold">
      <path class="rise" d="M76 185V231M53 208H98 M313 130V186M286 158H341 M369 248V278M354 263H383" stroke-width="12" />
    </g>
    <g v-else-if="motion.name === 'DEFEAT'" class="dust">
      <path class="settle" d="M132 503Q79 488 58 507M264 504Q314 482 345 506M92 528H28M306 525H362" />
    </g>
  </svg>
</template>

<script setup>
import { computed } from 'vue'
import { stageGrip } from './characterRig'
import { combatReactions } from './characterCombatActions'

const props = defineProps({ motion: { type: Object, required: true }, nearLead: Boolean, paused: Boolean })
const anchor = computed(() => {
  const clip = combatReactions[props.motion.name]
  const { x, y } = clip ? stageGrip(clip, false) : stageGrip(props.motion.clip, props.nearLead)
  return 'translate(' + x + ' ' + y + ')'
})
</script>

<style scoped>
.combat-cue {
  --period: 650ms;
  --running: running;
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
  filter: drop-shadow(0 1px 1px rgb(61 42 21 / 65%));
}
.sky {
  color: #88e4ff;
}
.flame {
  color: #ff9550;
}
.gold {
  color: #ffdc61;
}
.wind {
  color: #f7fbff;
}
.leaf {
  color: #84f5b5;
}
.dust {
  color: #d7bc94;
}
.combat-cue > g > * {
  opacity: 0;
  animation-duration: var(--period);
  animation-fill-mode: both;
  animation-play-state: var(--running);
}
.converge {
  animation-name: gather;
}
.release {
  animation-name: release;
}
.rise {
  animation-name: rise;
}
.parry {
  animation-name: parry;
}
.slip {
  animation-name: slip;
}
.impact {
  animation-name: impact;
}
.settle {
  animation-name: settle;
}
@keyframes gather {
  0%,
  19% {
    opacity: 0;
    transform: scale(1.7) rotate(-80deg);
  }
  49% {
    opacity: 0.9;
  }
  100% {
    opacity: 0.9;
    transform: scale(0.7) rotate(110deg);
  }
}
@keyframes release {
  0%,
  42% {
    opacity: 0;
    transform: scale(0.5);
  }
  55% {
    opacity: 1;
    transform: scale(1);
  }
  90%,
  100% {
    opacity: 0;
    transform: translate(164px, -20px);
  }
}
@keyframes rise {
  0%,
  22% {
    opacity: 0;
    transform: translateY(28px);
  }
  47%,
  65% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translateY(-112px);
  }
}
@keyframes parry {
  0%,
  18% {
    opacity: 0;
    transform: scale(0.65);
  }
  36%,
  49% {
    opacity: 1;
    transform: scale(1);
  }
  80%,
  100% {
    opacity: 0;
    transform: translateX(23px) scale(1.18);
  }
}
@keyframes slip {
  0%,
  22% {
    opacity: 0;
    transform: translateX(34px);
  }
  43% {
    opacity: 0.95;
  }
  78%,
  100% {
    opacity: 0;
    transform: translateX(-58px);
  }
}
@keyframes impact {
  0%,
  6% {
    opacity: 0;
    transform: translateX(-15px);
  }
  21% {
    opacity: 1;
  }
  65%,
  100% {
    opacity: 0;
    transform: translateX(30px);
  }
}
@keyframes settle {
  0%,
  43% {
    opacity: 0;
  }
  62% {
    opacity: 1;
  }
  98%,
  100% {
    opacity: 0;
    transform: translateY(-34px);
  }
}
@media (prefers-reduced-motion: reduce) {
  .combat-cue {
    display: none;
  }
}
</style>
