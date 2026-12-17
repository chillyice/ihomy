<template>
  <span v-if="motion" :key="skill" class="work-scene" :class="{ 'has-impact': !motion.sheet }">
    <HomesteadCharacter
      class="worker"
      :work-skill="skill"
      :clip="workActions[skill]"
      :duration="parseFloat(motion.period) * 1000"
      repeat
      :paused="paused"
    />
    <span v-if="motion.sheet" class="work-motion" :class="{ 'is-paused': paused }" aria-hidden="true">
      <img :src="motion.sheet" :style="{ animationDuration: motion.period }" alt="" />
    </span>
  </span>
  <img v-else :src="skillArt[skill]" alt="" width="40" height="40" />
</template>

<script setup>
import { computed } from 'vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
import { workActions } from './characterActions'
import { skillArt } from './skillArt'
import dairy from '@/assets/games/homestead/work-dairy.webp'
import fishery from '@/assets/games/homestead/work-fishery.webp'
import mill from '@/assets/games/homestead/work-mill.webp'
import salvage from '@/assets/games/homestead/work-salvage.webp'
import convert from '@/assets/games/homestead/work-convert.webp'

const props = defineProps({ skill: { type: String, required: true }, paused: Boolean })
const motions = {
  WOOD: { period: '1.6s' },
  FORAGE: { period: '2s' },
  RANCH: { period: '2.4s' },
  FARM: { period: '2s' },
  FISHING: { period: '2.4s' },
  STONE: { period: '1.4s' },
  SMITH: { period: '1.1s' },
  COOKING: { period: '1.8s' },
  BREWING: { period: '2.2s' },
  DAIRY: { sheet: dairy, period: '1.4s' },
  FISHERY: { sheet: fishery, period: '2s' },
  MILL: { sheet: mill, period: '1.8s' },
  SEWING: { period: '1.4s' },
  CRAFT: { period: '1.6s' },
  ALCHEMY: { period: '2.4s' },
  SALVAGE: { sheet: salvage, period: '1.8s' },
  CONVERT: { sheet: convert, period: '2.4s' },
  TRADE: { period: '2.2s' },
  ENHANCE: { period: '2s' },
  STARGAZING: { period: '3.2s' },
  GEMCUTTING: { period: '1.8s' },
}
const motion = computed(() => motions[props.skill])
</script>

<style scoped>
.work-scene {
  display: inline-flex;
  flex: none;
  align-items: flex-end;
  width: 86px;
  height: 64px;
}
.work-scene > .worker {
  width: 68%;
  height: 100%;
}
.work-scene.has-impact > .worker {
  width: 100%;
}
.work-scene > .work-motion {
  width: 40%;
  height: auto;
  aspect-ratio: 1;
  margin-inline-start: -8%;
}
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
