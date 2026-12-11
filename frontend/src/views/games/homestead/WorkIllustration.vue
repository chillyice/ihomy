<template>
  <span v-if="motion" :key="skill" class="work-motion" :class="{ 'is-paused': paused }" aria-hidden="true">
    <img :src="motion.sheet" :style="{ animationDuration: motion.period }" alt="" />
  </span>
  <img v-else :src="skillArt[skill]" alt="" width="40" height="40" />
</template>

<script setup>
import { computed } from 'vue'
import { skillArt } from './skillArt'
import fishing from '@/assets/games/homestead/work-fishing.webp'
import stone from '@/assets/games/homestead/work-stone.webp'
import smith from '@/assets/games/homestead/work-smith.webp'
import cooking from '@/assets/games/homestead/work-cooking.webp'

const props = defineProps({ skill: { type: String, required: true }, paused: Boolean })
const motions = {
  FISHING: { sheet: fishing, period: '2.4s' },
  STONE: { sheet: stone, period: '1.4s' },
  SMITH: { sheet: smith, period: '1.1s' },
  COOKING: { sheet: cooking, period: '1.8s' },
}
const motion = computed(() => motions[props.skill])
</script>

<style scoped>
:where(.work-motion) {
  width: 40px;
  height: 40px;
}
.work-motion {
  display: inline-block;
  flex: none;
  overflow: hidden;
}
.work-motion > img {
  display: block;
  width: 200%;
  max-width: none;
  height: 100%;
}
@media (prefers-reduced-motion: no-preference) {
  .work-motion:not(.is-paused) > img {
    animation: working-pose 1s step-end infinite;
  }
}
@keyframes working-pose {
  0%,
  100% {
    transform: translateX(0);
  }
  65% {
    transform: translateX(-50%);
  }
}
</style>
