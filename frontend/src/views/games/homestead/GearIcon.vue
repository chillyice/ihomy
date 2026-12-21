<template>
  <span aria-hidden="true" class="gear-icon" :data-hs-item="code || undefined">
    <ToolArt v-if="tool" class="gear-art" :code="code" :tier="tier" :crowned="crowned" />
    <span v-else-if="art" class="gear-art" :style="art" />
    <span :class="{ 'gear-glyph': art || tool }">{{ fallback || (tool ? '🛠️' : '') }}</span>
  </span>
</template>

<script setup>
import { computed } from 'vue'
import { gearArtwork } from './gearArt'
import ToolArt, { isTieredTool } from './ToolArt'
import { useToolGrowth } from './toolGrowth'

const props = defineProps({ code: String, fallback: String, tier: Number })
const tool = computed(() => isTieredTool(props.code))
const { tier, crowned } = useToolGrowth(props)
const art = computed(() => gearArtwork(props.code))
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
