<template>
  <span v-if="motion" :key="skill" class="work-scene">
    <HomesteadCharacter
      class="worker"
      :work-skill="skill"
      :clip="workActions[skill]"
      :duration="parseFloat(motion.period) * 1000"
      repeat
      :paused="paused"
    />
    <span class="work-motion" :class="{ 'is-paused': paused }" aria-hidden="true">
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
import wood from '@/assets/games/homestead/work-wood.webp'
import forage from '@/assets/games/homestead/work-forage.webp'
import ranch from '@/assets/games/homestead/work-ranch.webp'
import farm from '@/assets/games/homestead/work-farm.webp'
import fishing from '@/assets/games/homestead/work-fishing.webp'
import stone from '@/assets/games/homestead/work-stone.webp'
import smith from '@/assets/games/homestead/work-smith.webp'
import brewing from '@/assets/games/homestead/work-brewing.webp'
import dairy from '@/assets/games/homestead/work-dairy.webp'
import fishery from '@/assets/games/homestead/work-fishery.webp'
import mill from '@/assets/games/homestead/work-mill.webp'
import sewing from '@/assets/games/homestead/work-sewing.webp'
import craft from '@/assets/games/homestead/work-craft.webp'
import alchemy from '@/assets/games/homestead/work-alchemy.webp'
import salvage from '@/assets/games/homestead/work-salvage.webp'
import convert from '@/assets/games/homestead/work-convert.webp'
import trade from '@/assets/games/homestead/work-trade.webp'
import enhance from '@/assets/games/homestead/work-enhance.webp'
import cooking from '@/assets/games/homestead/work-cooking.webp'

const props = defineProps({ skill: { type: String, required: true }, paused: Boolean })
const motions = {
  WOOD: { sheet: wood, period: '1.6s' },
  FORAGE: { sheet: forage, period: '2s' },
  RANCH: { sheet: ranch, period: '2.4s' },
  FARM: { sheet: farm, period: '2s' },
  FISHING: { sheet: fishing, period: '2.4s' },
  STONE: { sheet: stone, period: '1.4s' },
  SMITH: { sheet: smith, period: '1.1s' },
  COOKING: { sheet: cooking, period: '1.8s' },
  BREWING: { sheet: brewing, period: '2.2s' },
  DAIRY: { sheet: dairy, period: '1.4s' },
  FISHERY: { sheet: fishery, period: '2s' },
  MILL: { sheet: mill, period: '1.8s' },
  SEWING: { sheet: sewing, period: '1.4s' },
  CRAFT: { sheet: craft, period: '1.6s' },
  ALCHEMY: { sheet: alchemy, period: '2.4s' },
  SALVAGE: { sheet: salvage, period: '1.8s' },
  CONVERT: { sheet: convert, period: '2.4s' },
  TRADE: { sheet: trade, period: '2.2s' },
  ENHANCE: { sheet: enhance, period: '2s' },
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
