<template>
  <div class="vista" :style="backdrop">
    <div class="model" :class="{ indoor: tile, workshop }">
      <YardLandmark :key="row.code + level" :code="row.code" :level="level" :max-level="row.maxLevel" />
      <YardActivity v-if="row.level === level" :phase="row.phase" />
    </div>
    <strong v-if="title">{{ title }}</strong>
  </div>
</template>
<script setup>
import { computed } from 'vue'
import YardLandmark from './YardLandmark.vue'
import YardActivity from './YardActivity.vue'
import peaks from '../../../assets/games/homestead/landscape/peaks.webp'
import { isTraining, practiceBackdrop } from './trainingPeak'
import { workshopScene, siteBackdrop } from './siteGrowth'
import home from '../../../assets/games/homestead/atlas/home.webp'
const props = defineProps({ row: Object, level: Number, title: String })
const sheets = import.meta.glob('../../../assets/games/homestead/atlas/set-*.webp', { eager: true, import: 'default' })
const workshop = computed(() => workshopScene(props.row, props.level))
const tile = computed(() => siteBackdrop(props.row, props.level))
const backdrop = computed(() => {
  if (workshop.value) return { backgroundImage: 'url(' + workshop.value + ')' }
  if (isTraining(props.row.code)) return { ...practiceBackdrop(props.row.code), backgroundImage: 'url(' + peaks + ')' }
  const t = tile.value
  if (!t) return { backgroundImage: 'url(' + home + ')' }
  return {
    backgroundImage: 'url(' + sheets['../../../assets/games/homestead/atlas/set-' + t.sheet + '.webp'] + ')',
    backgroundSize: '304% 304%',
    backgroundPosition: (t.index % 3) * 49.5 + 0.5 + '% ' + (Math.floor(t.index / 3) * 49.5 + 0.5) + '%',
  }
})
</script>
<style scoped>
.vista {
  position: relative;
  overflow: hidden;
  border-radius: 12px;
  isolation: isolate;
  aspect-ratio: 16/9;
  background: center/cover;
}
.vista:has(strong):before {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, #0d241fb3, transparent 44%, #19251450);
}
.model {
  position: absolute;
  bottom: 2%;
  width: 61%;
  left: 20%;
  filter: drop-shadow(0 3px 4px #22160478);
}
.indoor {
  width: 37%;
  left: 61%;
  bottom: 1%;
}
.model.workshop {
  width: 21%;
  left: auto;
  right: 2%;
}
strong {
  position: absolute;
  left: 8px;
  top: 6px;
  color: #fff4d7;
  font: 600 13px/1.3 var(--hs-font);
  text-shadow: 0 1px 5px #172813;
}
@media (prefers-reduced-motion: no-preference) {
  .model .yard-landmark {
    animation: settle 0.38s ease-out;
  }
}
@keyframes settle {
  from {
    opacity: 0;
    transform: translateY(-8px);
  }
}
</style>
