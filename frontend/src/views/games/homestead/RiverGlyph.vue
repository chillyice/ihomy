<template>
  <svg class="river-glyph" viewBox="0 0 32 32" aria-hidden="true">
    <path :d="riverGlyphs[name]" />
  </svg>
</template>

<script setup>
import { riverGlyphs } from './riverGlyphs'

defineProps({ name: { type: String, required: true } })
</script>

<style scoped>
.river-glyph {
  width: 1em;
  height: 1em;
  flex: none;
  fill: none;
  stroke: currentColor;
  stroke-width: 2.1;
  stroke-linecap: round;
  stroke-linejoin: round;
  vertical-align: middle;
}
</style>
