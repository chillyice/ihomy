<template>
  <div ref="menu" class="bb-home">
    <div class="bb-mascot" aria-hidden="true">
      <div class="bb-orbit">
        <BubbleOrb v-for="(v, i) in [1, 2, 3, 7, 4, 5, 3, 2, 1]" :key="i" :value="v" />
        <img :src="dragon" alt="" />
      </div>
    </div>
    <div class="bb-navigation">
      <div class="bb-logo" :class="{ 'is-en': locale === 'en' }">
        <h1 :aria-label="text('brand')">
          <span v-for="(ch, i) of text('brand')" :key="i" aria-hidden="true">{{ ch }}</span>
        </h1>
        <div class="bb-ribbon">
          <span>{{ text('island') }}</span>
        </div>
      </div>
      <div class="bb-start">
        <button type="button" class="bb-main" @click="emit('choose', 'story')">
          <svg viewBox="0 0 32 32" width="32" height="32" aria-hidden="true">
            <path d="M7 5 Q7 1 11 3L29 14Q32 16 29 18L11 29Q7 31 7 27Z" fill="currentColor" />
          </svg>
          <span
            >{{ text('start') }}<small>{{ text('level', { n: level }) }} · {{ text('names.' + (level - 1)) }}</small></span
          >
        </button>
        <button type="button" class="bb-map" :title="text('map')" @click="emit('choose', 'levels')">
          <svg viewBox="0 0 36 32" aria-hidden="true">
            <path d="M2 6 13 2 24 6 34 2V26L24 30 13 26 2 30Z" fill="#ffffbf" stroke="#984a0c" stroke-width="2.1" stroke-linejoin="round" />
            <path d="M13 3V25L24 29V7Z" fill="#ffd363" />
            <path d="M5 22Q8 10 16 17T29 8" stroke="#b36114" stroke-width="2.3" stroke-linecap="round" stroke-dasharray="2 4" fill="none" />
            <path d="M24 7 31 13M31 6 24 13" stroke="#ff5352" stroke-width="3" stroke-linecap="round" />
          </svg>
          {{ text('levels') }}
        </button>
      </div>
      <div class="bb-modes">
        <button
          v-for="mode of ['classic', 'endless', 'local', 'online']"
          :key="mode"
          :class="mode"
          type="button"
          @click="emit('choose', mode)"
        >
          <span>
            <svg v-if="mode === 'classic'" viewBox="0 0 48 48" aria-hidden="true">
              <circle cx="24" cy="14" r="9" fill="#ffdb57" />
              <circle cx="14" cy="31" r="9" fill="#ff7a96" />
              <circle cx="34" cy="31" r="9" fill="#5cfade" />
              <path d="M20 12l2-2M10 29l2-2M30 29l2-2" stroke="white" stroke-width="3" stroke-linecap="round" />
            </svg>
            <svg v-else-if="mode === 'endless'" viewBox="0 0 48 48" aria-hidden="true">
              <path d="M24 24C-3 -10 -3 58 24 24S51 58 24 24Z" fill="none" stroke="white" stroke-width="5.6" stroke-linecap="round" />
            </svg>
            <svg v-else-if="mode === 'local'" viewBox="0 0 48 48" aria-hidden="true">
              <circle cx="32" cy="16" r="7" fill="#ffef9e" />
              <path d="M23 37Q22 25 32 25T43 37Z" fill="#ffef9e" />
              <circle cx="17" cy="18" r="8" fill="white" />
              <path d="M5 38Q6 28 17 28T29 38Z" stroke="#fa7564" stroke-width="2" fill="white" />
            </svg>
            <svg v-else viewBox="0 0 48 48" fill="none" stroke="white" stroke-width="3" aria-hidden="true">
              <circle cx="24" cy="24" r="16" />
              <ellipse cx="24" cy="24" rx="7.5" ry="16" />
              <path d="M9 19Q24 16 39 19M9 29Q24 32 39 29" />
            </svg>
          </span>
          {{ mode === 'classic' ? $t('games.embedded.bubble.classic') : text(mode) }}
        </button>
      </div>
    </div>
  </div>
</template>
<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import { gsap } from 'gsap'
import dragon from '@/assets/games/bubble/dragon.svg'
import BubbleOrb from './BubbleOrb.vue'
defineProps({ text: { type: Function, required: true }, locale: { type: String, required: true }, level: { type: Number, required: true } })
const emit = defineEmits(['choose'])
const menu = ref(null)
let entrance
onMounted(() => {
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
  entrance = gsap.context(() => {
    gsap.from('.bb-mascot, .bb-logo, .bb-start, .bb-modes', { opacity: 0, y: 18, duration: 0.42, stagger: 0.065, ease: 'back.out(1.6)' })
  }, menu.value)
})
onBeforeUnmount(() => entrance?.revert())
</script>
<style scoped>
.bb-home {
  --unit: min(1cqw, 1.56cqh, 13px);
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  gap: calc(var(--unit) * 4);
  padding-bottom: 3cqh;
  font-size: var(--unit);
}
.bb-mascot {
  width: 42em;
  flex: none;
}
.bb-orbit {
  aspect-ratio: 1;
  position: relative;
}
.bb-orbit img {
  width: 80%;
  position: absolute;
  top: 11%;
  left: 10%;
  filter: drop-shadow(0 1.7em 1em #003d6566);
}
.bb-orbit .bb-orb {
  position: absolute;
  width: 18%;
  filter: drop-shadow(0 0.6em 0.65em #004b8675);
}
.bb-orbit :nth-child(1) {
  left: 8%;
  top: 9%;
  width: 17%;
}
.bb-orbit :nth-child(2) {
  left: 0;
  top: 24%;
  width: 10%;
}
.bb-orbit :nth-child(3) {
  left: 23%;
  top: 0;
  width: 10%;
}
.bb-orbit :nth-child(4) {
  right: 3%;
  top: 5%;
  width: 18%;
}
.bb-orbit :nth-child(5) {
  right: 22%;
  top: 1%;
  width: 9%;
}
.bb-orbit :nth-child(6) {
  right: 4%;
  bottom: 18%;
  width: 15%;
}
.bb-orbit :nth-child(7) {
  right: 17%;
  bottom: 7%;
  width: 13%;
}
.bb-orbit :nth-child(8) {
  right: 3%;
  bottom: 6%;
  width: 10%;
}
.bb-orbit :nth-child(9) {
  left: 20%;
  bottom: 4%;
  width: 9%;
}
.bb-navigation {
  width: 35em;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 3.6em;
}
.bb-logo {
  align-self: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  transform: rotate(-4deg);
  padding-bottom: 0.8em;
}
.bb-logo h1 {
  display: flex;
  justify-content: center;
  font-weight: 1000;
  line-height: 1.13;
  white-space: pre;
  font-size: 10em;
  margin: 0;
  color: #fff9cb;
  letter-spacing: 0.03em;
  -webkit-text-stroke: 0.115em #114077;
  paint-order: stroke fill;
  text-shadow:
    0 0.075em #12487c,
    0 0.108em #072d63;
  filter: drop-shadow(0 -0.035em #a7fffc) drop-shadow(0.025em 0 #7ae9ff);
}
.bb-logo h1 span {
  display: inline-block;
  paint-order: stroke fill;
}
.bb-logo h1 span:nth-child(odd) {
  transform: rotate(-6deg);
}
.bb-logo h1 span:nth-child(even) {
  transform: translateY(-0.066em) rotate(5deg);
  color: #ffd75a;
}
.bb-logo.is-en h1 {
  font-size: 5.7em;
  letter-spacing: -0.03em;
}
.bb-ribbon {
  color: white;
  margin-top: 0.75em;
  padding: 0.65em 4.1em 0.72em;
  background: linear-gradient(180deg, #ff8872, #f44357 68%, #cf284c);
  clip-path: polygon(0 0, 100% 0, 94% 50%, 100% 100%, 0 100%, 6% 50%);
  box-shadow:
    inset 0 0.19em #ffffcc,
    inset 0 -0.19em #ffad66;
  text-shadow: 0 2px #c33244;
}
.bb-ribbon span {
  display: block;
  font-size: 2.1em;
  letter-spacing: 0.33em;
  text-indent: 0.33em;
  font-weight: 1000;
  line-height: 1.05;
}
.is-en .bb-ribbon span {
  letter-spacing: 0.12em;
  text-indent: 0.12em;
}
.bb-home button {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: none;
  font: inherit;
  background: none;
  color: white;
  cursor: pointer;
  transition: transform 0.15s ease;
  touch-action: manipulation;
}
.bb-home button:focus-visible {
  outline: 3px solid white;
  outline-offset: 6px;
  border-radius: 20px;
}
.bb-start {
  display: flex;
  align-items: stretch;
  gap: 1.5em;
}
.bb-start button {
  height: 7.8em;
  border-radius: 4em;
  color: #74330b;
  background: linear-gradient(#fff7a4 0%, #ffe25a 32%, #ffb631 94%);
  border: 0.3em solid #fff9ca;
  box-shadow:
    inset 0 -0.4em #ffa21b,
    0 0.44em #d86116,
    0 0.75em #07446e,
    0 0.95em 1.7em #07325080;
}
.bb-start .bb-main {
  flex: 1;
  gap: 1em;
}
.bb-main svg {
  width: 2.8em;
  height: auto;
  color: #a6480e;
}
.bb-main span {
  display: flex;
  flex-direction: column;
  font-weight: 1000;
  font-size: 2.6em;
  line-height: 1.12;
  text-shadow: 0 1px #fff3a7;
}
.bb-main small {
  display: block;
  margin-top: 0.3em;
  font-size: max(10px, 0.52em);
  font-weight: 750;
}
.bb-start .bb-map {
  flex-direction: column;
  gap: 0.22em;
  font-weight: 900;
  line-height: 1.15;
  font-size: 1.35em;
  width: 5.78em;
  height: 5.78em;
  box-shadow:
    inset 0 -0.26em #ffa21b,
    0 0.32em #d86116,
    0 0.55em #07446e,
    0 0.69em 1.2em #07325080;
}
.bb-map svg {
  width: 2.4em;
}
.bb-modes {
  display: flex;
  justify-content: space-between;
}
.bb-modes button {
  width: 25%;
  font-size: max(12px, 1.73em);
  font-weight: 850;
  flex-direction: column;
  gap: 0.52em;
  white-space: nowrap;
  line-height: 1.25;
  text-shadow:
    0 2px 3px #03325d,
    0 0 8px #043764;
}
.bb-modes span {
  width: 3.8em;
  aspect-ratio: 1;
  display: grid;
  place-items: center;
  border-radius: 50%;
  border: 0.14em solid #e4ffff;
  background: linear-gradient(#67ffe2, #04baaa 52%, #009188);
  box-shadow:
    inset 0 -0.18em #02667866,
    0 0.22em #07446c,
    0 0.5em 1em #08366763;
}
.bb-modes .local span {
  background: linear-gradient(#ffbd86, #ff735c 52%, #ed4359);
}
.bb-modes .online span {
  background: linear-gradient(#a6adff, #8270ff 52%, #5643df);
}
.bb-modes svg {
  width: 78%;
  filter: drop-shadow(0 0.095em 0.025em #18287266);
}
@media (hover: hover) {
  .bb-home button:hover {
    transform: translateY(-3px);
  }
}
.bb-home button:active {
  transform: translateY(3px);
}
@container (aspect-ratio < 1 / 1) {
  .bb-home {
    --unit: min(2.32cqw, 1.04cqh, 13px);
    flex-direction: column;
    gap: 0;
  }
  .bb-mascot {
    width: 39em;
    margin-bottom: -2em;
  }
  .bb-navigation {
    gap: 3em;
    width: 37em;
  }
  .bb-orbit :nth-child(9) {
    display: none;
  }
}
@container (height < 420px) and (aspect-ratio >= 1 / 1) {
  .bb-home {
    --unit: min(1.15cqw, 1.65cqh);
  }
  .bb-navigation {
    gap: 2.7em;
    width: 40em;
  }
  .bb-modes span {
    width: 3.1em;
  }
  .bb-start .bb-map {
    font-size: 1.7em;
    height: 4.59em;
    width: 4.59em;
  }
  .bb-map svg {
    width: 2em;
  }
  .bb-main span {
    font-size: 2.9em;
  }
}
@media (prefers-reduced-motion: no-preference) {
  .bb-orbit {
    animation: swim 4.6s ease-in-out infinite;
  }
  .bb-orbit .bb-orb {
    animation: swim 3.9s ease-in-out infinite alternate-reverse;
  }
  .bb-orbit .bb-orb:nth-child(odd) {
    animation-delay: -2.3s;
  }
}
@keyframes swim {
  0%,
  100% {
    transform: translateY(-1.5%);
  }
  50% {
    transform: translateY(2.5%);
  }
}
</style>
