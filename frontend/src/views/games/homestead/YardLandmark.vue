<script setup>
import { computed } from 'vue'
import { yardLandmarkSvg } from './yardLandmark.js'

const props = defineProps({
  code: { type: String, required: true },
  level: { type: Number, required: true },
  maxLevel: { type: Number, default: 10 },
})

// 独立图像让每个场所都可以安全复用同名颜料、纹样和构件。
const source = computed(() => {
  const svg = yardLandmarkSvg(props.code, props.level, props.maxLevel)
  return `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg)}`
})
</script>

<template>
  <img class="yard-landmark" :src="source" width="160" height="120" alt="" aria-hidden="true" draggable="false" />
</template>

<style scoped>
.yard-landmark {
  display: block;
  width: 100%;
  height: auto;
  user-select: none;
}
</style>
