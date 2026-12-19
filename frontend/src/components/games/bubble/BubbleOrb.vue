<template>
  <canvas ref="orb" class="bb-orb" width="160" height="160" aria-hidden="true"></canvas>
</template>
<script setup>
import { ref, watchPostEffect } from 'vue'
import { drawOrb } from '@/utils/games/bubbleArt'
const props = defineProps({ value: { type: Number, required: true } })
const orb = ref(null)
watchPostEffect(() => {
  if (!orb.value) return
  const ctx = orb.value.getContext('2d')
  ctx.clearRect(0, 0, 160, 160)
  drawOrb(ctx, 80, 80, props.value, 78)
})
</script>
<style scoped>
.bb-orb {
  display: block;
  aspect-ratio: 1;
  height: auto;
  pointer-events: none;
}
</style>
