<template>
  <svg :x="x" :y="y" :width="width" :height="height" :viewBox="viewBox" overflow="hidden">
    <image :href="atlas" :width="512" :height="340" />
  </svg>
</template>

<script setup>
import { computed } from 'vue'
import atlas from '@/assets/games/homestead/character-c.png'

// Original drawing coordinates, followed by the top-left corner in the packed atlas.
const parts = {
  head: [119, 51, 147, 183, 1, 1],
  coat: [127, 202, 131, 209, 150, 1],
  nearArm: [115, 239, 59, 85, 283, 1],
  farArm: [229, 244, 38, 77, 344, 1],
  nearForearm: [104, 313, 55, 56, 384, 1],
  farForearm: [243, 314, 35, 54, 441, 1],
  nearHand: [104, 357, 44, 41, 1, 212],
  farHand: [250, 359, 30, 39, 47, 212],
  nearLeg: [121, 399, 80, 127, 79, 212],
  farLeg: [193, 402, 74, 122, 161, 212],
}
const props = defineProps({ name: { type: String, required: true } })
const rect = computed(() => parts[props.name])
const x = computed(() => rect.value[0])
const y = computed(() => rect.value[1])
const width = computed(() => rect.value[2])
const height = computed(() => rect.value[3])
const viewBox = computed(() => rect.value.slice(4).concat(width.value, height.value).join(' '))
</script>
