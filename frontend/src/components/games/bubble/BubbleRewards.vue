<template>
  <div class="bb-rewards">
    <div v-if="state.combo >= 2 && state.grid.length <= 10" :key="state.combo" class="bb-streak" :class="{ 'is-hot': state.combo >= 3 }">
      <b>{{ text('combo', { n: state.combo }) }}</b>
      <span>×{{ comboMultiplier(state.combo) }}</span>
    </div>
    <div
      v-if="hit?.points"
      :key="'burst' + state.shots"
      class="bb-burst"
      :class="{ 'is-surge': hit.tideBonus, 'is-small': !title }"
      role="status"
    >
      <div v-if="title" class="bb-call">{{ title }}</div>
      <div class="bb-gain">
        <b>+{{ hit.points }}</b>
      </div>
      <span v-if="hit.tideBonus" class="bb-award">{{ text('bonus', { n: hit.tideBonus }) }}</span>
    </div>
  </div>
</template>
<script setup>
import { computed } from 'vue'
import { comboMultiplier } from '@/utils/games/bubbleEngine'

const props = defineProps({
  state: { type: Object, required: true },
  hit: Object,
  text: { type: Function, required: true },
})

// 一发可能同时触发救援、充能和连击。只喊出一个称号，数字始终是这一发实际入账的总分。
const title = computed(() => {
  const { hit, text } = props
  if (hit.tideBonus) return text('tide')
  if (hit.rescued) return text('saved', { n: hit.rescued })
  if (hit.waveClear) return text('waveClear')
  if (hit.charged) return text('blastReady')
  if (hit.dropped.length >= 3) return text('cascade', { n: hit.dropped.length })
  if (hit.bomb) return text('blastHit')
  const count = hit.popped.length + hit.dropped.length
  if (count >= 6) return text('bigClear', { n: count })
  if (hit.popped.length && hit.path.length > 3) return text('bank')
  if (hit.cracked.length) return text('thaw')
  return ''
})
</script>
<style scoped>
.bb-rewards {
  position: absolute;
  inset: 0;
  pointer-events: none;
  container-type: inline-size;
  font-weight: 1000;
  text-align: center;
  line-height: 1;
  color: white;
}
.bb-streak {
  position: absolute;
  right: 3%;
  bottom: 25.7%;
  display: grid;
  justify-items: center;
  gap: 0.6cqw;
  transform: rotate(-6deg);
  font-size: 4.5cqw;
  color: #b7ffff;
  text-shadow:
    0 0.5cqw #047fa7,
    0 0.95cqw #022b63,
    0 0 1.5cqw #002754;
}
.bb-streak.is-hot {
  color: #ffef68;
  text-shadow:
    0 0.5cqw #e05b11,
    0 0.95cqw #602549,
    0 0 1.5cqw #993d04;
}
.bb-streak span {
  font-size: 3.9cqw;
  color: white;
}
.bb-burst {
  position: absolute;
  inset: 50% 0 auto;
  display: grid;
  justify-items: center;
  gap: 0.5cqw;
  transform: translateY(-50%) rotate(-5deg);
  animation: pop 980ms both;
  isolation: isolate;
  filter: drop-shadow(0 1cqw 1.25cqw #002857a8);
}
.bb-burst::before {
  content: '';
  position: absolute;
  top: 50%;
  left: 50%;
  width: 72%;
  aspect-ratio: 1.85;
  background: radial-gradient(ellipse, #002460b0, #03488d73 32%, transparent 70%);
  transform: translate(-50%, -50%);
}
.bb-call {
  position: relative;
  font-size: 6.7cqw;
  -webkit-text-stroke: 1.6cqw #064576;
  paint-order: stroke fill;
  text-shadow: 0 1cqw #06355f;
}
.bb-gain {
  position: relative;
  font-size: 13cqw;
  font-style: italic;
  line-height: 1.18;
  letter-spacing: -0.035em;
  color: #ffec70;
  -webkit-text-stroke: 1.2cqw #a63c14;
  paint-order: stroke fill;
  text-shadow:
    0 0.7cqw #fc8421,
    0 1.4cqw #853014;
}
.bb-gain b {
  font-weight: inherit;
}
.bb-gain::before,
.bb-gain::after {
  content: '';
  position: absolute;
  top: 15%;
  right: 113%;
  width: 6cqw;
  height: 8cqw;
  background: linear-gradient(white 30%, #ffdb40);
  clip-path: polygon(50% 0, 62% 35%, 100% 50%, 62% 64%, 50% 100%, 38% 64%, 0 50%, 38% 35%);
}
.bb-gain::after {
  top: 42%;
  left: 113%;
}
.bb-burst.is-small .bb-gain {
  color: white;
  font-size: 10cqw;
  -webkit-text-stroke-color: #03629e;
  text-shadow: 0 1.2cqw #023967;
}
.is-surge::before {
  background: repeating-conic-gradient(#fff79b9e 0deg 5deg, transparent 6deg 18deg);
  mask-image: radial-gradient(ellipse, #000 14%, transparent 70%);
  width: 96%;
  aspect-ratio: 1.6;
}
.is-surge .bb-call {
  font-size: 9.5cqw;
  -webkit-text-stroke-color: #ad3152;
  text-shadow: 0 1.2cqw #8b213d;
}
.bb-award {
  position: relative;
  margin-top: 1.6cqw;
  background: linear-gradient(100deg, transparent, #b61e4a 12% 88%, transparent);
  padding: 1.1cqw 7cqw;
  font-size: 4.2cqw;
  color: #fffbc6;
}
@media (prefers-reduced-motion: no-preference) {
  .bb-streak {
    animation: bump 370ms cubic-bezier(0.25, 1.8, 0.4, 1);
  }
  .bb-gain::before,
  .bb-gain::after {
    animation: glint 720ms ease-out both;
  }
}
@keyframes bump {
  from {
    transform: scale(0.5) rotate(-17deg);
  }
}
@keyframes glint {
  0%,
  100% {
    transform: scale(0);
  }
  35% {
    transform: scale(1.3) rotate(90deg);
  }
  80% {
    transform: scale(0.8) rotate(170deg);
  }
}
@keyframes pop {
  0% {
    opacity: 0;
    transform: translateY(-26%) rotate(-9deg) scale(0.48);
  }
  14% {
    opacity: 1;
    transform: translateY(-48%) rotate(-4deg) scale(1.1);
  }
  26% {
    transform: translateY(-50%) rotate(-5deg);
  }
  62% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translateY(-99%) rotate(-5deg) scale(0.89);
  }
}
@media (prefers-reduced-motion: reduce) {
  .bb-burst {
    transform: translateY(-50%);
    animation: fade 850ms both;
  }
}
@keyframes fade {
  0%,
  75% {
    opacity: 1;
  }
  100% {
    opacity: 0;
  }
}
</style>
