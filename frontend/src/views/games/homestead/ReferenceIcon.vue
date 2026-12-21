<template>
  <span
    v-if="art"
    class="reference-icon"
    :style="{ '--reference-size': size + 'px' }"
    :data-hs-item="art.kind === 'item' || art.kind === 'gear' ? code : undefined"
    aria-hidden="true"
  >
    <BestiaryPortrait v-if="art.kind === 'monster'" :code="art.code" class="portrait" />
    <GearIcon v-else-if="art.kind === 'gear'" :code="art.code" />
    <MaterialIcon v-else-if="art.kind === 'item'" :code="art.code" />
    <PlaceArt v-else-if="art.kind === 'place'" :code="art.code" :size="size" />
    <StatIcon v-else-if="art.kind === 'stat'" :code="art.code" :size="size" />
    <Compass v-else-if="art.kind === 'explore'" fill="currentColor" :width="size" :height="size" />
    <img v-else :src="art.src" alt="" :width="size" :height="size" />
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { Compass } from '@element-plus/icons-vue'
import BestiaryPortrait from './BestiaryPortrait.vue'
import GearIcon from './GearIcon.vue'
import MaterialIcon from './MaterialIcon.vue'
import PlaceArt from './PlaceArt.vue'
import StatIcon from './StatIcon.vue'
import { referenceIcon } from './referenceIcon'

const props = defineProps({
  code: [String, Number],
  skill: String,
  monster: String,
  size: { type: Number, default: 20 },
})
const art = computed(() => referenceIcon(props))
</script>

<style scoped>
.reference-icon {
  --reference-size: 20px;
  --hs-material-size: var(--reference-size);
  display: inline-grid;
  place-items: center;
  width: var(--reference-size);
  height: var(--reference-size);
  margin-inline-end: 4px;
  font-size: calc(var(--reference-size) / 1.15);
  line-height: 1;
  vertical-align: middle;
  flex: none;
}
.reference-icon .portrait {
  width: 100%;
  height: 100%;
}
.reference-icon img {
  object-fit: contain;
}
html.ht-mode .reference-icon {
  display: none;
}
</style>
