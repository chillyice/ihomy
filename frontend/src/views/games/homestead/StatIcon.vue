<template>
  <span v-if="art" class="hs-stat-icon" aria-hidden="true" :style="[art, { width: size + 'px', height: size + 'px' }]" />
</template>

<script setup>
import { computed } from 'vue'
import { statArt } from './statArt'

const props = defineProps({ code: { type: String, required: true }, size: { type: Number, default: 18 } })
const art = computed(() => statArt[props.code])
</script>

<style scoped>
.hs-stat-icon {
  display: inline-block;
  flex: none;
  vertical-align: middle;
  background-size: 400% 400%;
  background-repeat: no-repeat;
}
html.ht-mode .hs-stat-icon {
  display: none;
}
</style>
