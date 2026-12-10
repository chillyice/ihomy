<template>
  <span class="cs-icon" aria-hidden="true">
    <span v-if="art" class="cs-icon-art" :style="art" />
    <span :class="{ 'cs-icon-fallback': art }">{{ fallback }}</span>
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { combatSkillArt } from './combatSkillArt'

const props = defineProps({ code: { type: String, required: true }, fallback: { type: String, default: '✦' } })
const art = computed(() => combatSkillArt.get(props.code))
</script>

<style scoped>
.cs-icon {
  display: inline-grid;
  place-items: center;
  width: 1em;
  height: 1em;
  line-height: 1;
}
.cs-icon-art {
  width: 100%;
  height: 100%;
  background-size: 400% 400%;
  background-repeat: no-repeat;
}
.cs-icon-fallback,
html.ht-mode .cs-icon-art {
  display: none;
}
html.ht-mode .cs-icon-fallback {
  display: inline;
}
</style>
