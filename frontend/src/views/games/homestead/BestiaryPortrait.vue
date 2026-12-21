<template>
  <span v-if="art" class="bestiary-portrait" :style="art" aria-hidden="true" />
  <span v-else class="bestiary-portrait is-placeholder" aria-hidden="true">
    <Location v-if="code.startsWith('MAP_')" /><Aim v-else />
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { Aim, Location } from '@element-plus/icons-vue'
import { bestiaryArt } from './bestiaryArt'

const props = defineProps({ code: { type: String, required: true } })
const art = computed(() => bestiaryArt(props.code))
</script>

<style scoped>
.bestiary-portrait {
  display: inline-grid;
  place-items: center;
  width: 58px;
  height: 58px;
  background-size: 400% 400%;
  background-repeat: no-repeat;
}
.bestiary-portrait.is-placeholder {
  color: var(--gs-accent);
  font-size: 24px;
}
.bestiary-portrait.is-placeholder svg {
  width: 1em;
  height: 1em;
}
@media (max-height: 480px) {
  .bestiary-portrait {
    width: 34px;
    height: 34px;
  }
}
</style>
