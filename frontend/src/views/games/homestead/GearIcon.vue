<template>
  <span aria-hidden="true" class="gear-icon">
    <span v-if="art" class="gear-art" :style="art" />
    <span :class="{ 'gear-glyph': art }">{{ fallback }}</span>
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { gearArt } from './gearArt'

const props = defineProps({ code: String, fallback: String })
const art = computed(() => gearArt.get(props.code))
</script>

<style scoped>
.gear-art {
  display: inline-block;
  width: 1.15em;
  height: 1.15em;
  background-size: 400% 400%;
  background-repeat: no-repeat;
  vertical-align: -0.15em;
}
.gear-glyph,
html.ht-mode .gear-art {
  display: none;
}
html.ht-mode .gear-glyph {
  display: inline;
}
</style>
