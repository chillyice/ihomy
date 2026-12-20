<template>
  <foreignObject :x="x" :y="y" :width="size" :height="size" :class="{ lustre: luminous }">
    <div v-if="art" class="sprite" :style="art" />
    <span v-else :style="{ fontSize: size * 0.72 + 'px' }">{{ tile.tool?.icon || tile.icon }}</span>
  </foreignObject>
</template>

<script setup>
import { computed } from 'vue'
import { gearArtwork } from './gearArt'

const props = defineProps({ tile: { type: Object, required: true }, x: Number, y: Number, size: Number })
const art = computed(() => gearArtwork(props.tile.artCode))
const luminous = computed(() => ['RARE', 'EPIC', 'LEGENDARY'].includes(props.tile.quality) || props.tile.enhance > 0)
</script>

<style scoped>
.sprite {
  height: 100%;
  background-size: 400% 400%;
  background-repeat: no-repeat;
}
.lustre {
  filter: drop-shadow(0 0 2px #dbb573);
}
@media (prefers-reduced-motion: no-preference) {
  .lustre .sprite {
    animation: gear-lustre 5.2s ease-in-out infinite;
  }
}
@keyframes gear-lustre {
  0%,
  64%,
  100% {
    filter: brightness(1);
  }
  80% {
    filter: brightness(1.13);
  }
}
</style>
