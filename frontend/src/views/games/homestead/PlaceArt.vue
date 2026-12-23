<template>
  <span
    v-if="art"
    class="hs-place-icon"
    aria-hidden="true"
    :style="{
      '--hs-place-size': size == null ? undefined : size + 'px',
      ...art,
    }"
  />
</template>

<script setup>
import { computed } from 'vue'
import { isTraining } from './trainingPeak'
import { sprite } from './yardLandmark'
import { placeArt } from './placeArt'

const props = defineProps({ code: { type: String, default: '' }, size: { type: Number, default: null } })
const art = computed(() => {
  if (isTraining(props.code)) return sprite(props.code, 4, 5, 2)
  const cell = placeArt[props.code]
  return cell && { backgroundImage: 'url("' + cell.src + '")', backgroundPosition: cell.position }
})
</script>

<style scoped>
.hs-place-icon {
  --hs-place-size: 24px;
  display: inline-block;
  flex: none;
  width: var(--hs-place-size);
  height: var(--hs-place-size);
  vertical-align: middle;
  background-repeat: no-repeat;
  background-size: 400% 400%;
}
html.ht-mode .hs-place-icon {
  display: none;
}
</style>
