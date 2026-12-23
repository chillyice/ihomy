<script setup>
import { computed } from 'vue'
import { yardLayers } from './yardLandmark'
const props = defineProps({
  code: { type: String, required: true },
  level: { type: Number, required: true },
  maxLevel: { type: Number, default: 10 },
})
const layers = computed(() => yardLayers(props.code, Math.max(0, Math.min(props.level, props.maxLevel))))
</script>
<template>
  <span class="yard-landmark" aria-hidden="true">
    <span v-for="layer in layers" :key="layer.position" class="sprite" :class="layer.position" :style="layer.style"></span>
  </span>
</template>
<style scoped>
.yard-landmark {
  display: block;
  width: 100%;
  aspect-ratio: 4/3;
  position: relative;
  pointer-events: none;
}
.sprite {
  display: block;
  position: absolute;
  bottom: 8%;
  width: 100%;
  aspect-ratio: 272/198;
}
.size-1 {
  width: 68%;
  left: 16%;
}
.size-2 {
  width: 78%;
  left: 11%;
}
.size-3 {
  width: 88%;
  left: 6%;
}
.size-4 {
  width: 95%;
  left: 3%;
}
.stock {
  width: 30%;
  left: 5%;
  bottom: 10%;
}
.supply {
  width: 51%;
  bottom: 11%;
  left: 28%;
}
.lot {
  width: 49%;
  left: 9%;
  bottom: 19%;
  aspect-ratio: 142/112;
}
.rail {
  width: 33%;
  right: 7%;
  bottom: 9%;
  aspect-ratio: 142/112;
}
.side {
  width: 20%;
  left: 1%;
  bottom: 27%;
  aspect-ratio: 1;
}
.cart {
  width: 32%;
  right: 0;
  bottom: 18%;
  aspect-ratio: 142/112;
}
.placed,
.planned {
  width: 72%;
  left: 14%;
  aspect-ratio: 1;
  bottom: 2%;
}
.practice {
  transform-origin: center bottom;
  width: 70%;
  left: 15%;
  aspect-ratio: 1;
  bottom: 1%;
}
.planned {
  filter: grayscale(0.92);
  opacity: 0.54;
}
</style>
