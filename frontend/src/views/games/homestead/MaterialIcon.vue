<template>
  <span
    v-if="art"
    class="hs-material-icon"
    :style="{ backgroundImage: `url('${art.src}')`, backgroundPosition: art.position, backgroundSize: art.size }"
    :data-hs-item="code || undefined"
    aria-hidden="true"
  />
</template>

<script setup>
import { computed } from 'vue'
import { itemArt } from './productionArt'

const props = defineProps({ code: { type: String, default: '' } })
const art = computed(() => itemArt(props.code))
</script>

<style scoped>
.hs-material-icon {
  display: inline-block;
  width: var(--hs-material-size, 24px);
  height: var(--hs-material-size, 24px);
  flex: none;
  background-repeat: no-repeat;
  background-size: 400% 400%;
  vertical-align: middle;
}
html.ht-mode .hs-material-icon {
  display: none;
}
</style>
