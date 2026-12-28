<template>
  <el-select
    v-model="key"
    class="location-choose"
    filterable
    :placeholder="$t('windowTools.findAnchor')"
    :aria-label="$t('windowTools.pickAnchor')"
    :teleported="true"
  >
    <el-option v-if="key && !choices.some((d) => d.key === key)" :value="key" :label="$t('windowTools.verifyMark')" disabled />
    <el-option v-for="d in choices" :key="d.key" :label="d.label" :value="d.key">
      <span class="anchor-symbol" aria-hidden="true">{{ d.furnitureId ? '▥' : d.roomId ? '□' : '–' }}</span>
      {{ d.label }}
    </el-option>
  </el-select>
  <div v-if="target && target.key !== 'none'" class="location-picked">{{ target.label }}</div>
</template>
<script setup>
import { computed } from 'vue'
const props = defineProps({ choices: { type: Array, required: true } })
const key = defineModel({ type: String, default: '' })
const target = computed(() => props.choices.find((d) => d.key === key.value))
</script>
<style scoped>
.location-choose {
  width: 100%;
  min-width: 0;
}
.anchor-symbol {
  color: var(--el-color-primary);
  margin-right: 5px;
}
.location-picked {
  font-size: 12px;
  line-height: 1.55;
  overflow-wrap: anywhere;
  color: var(--el-text-color-secondary);
  margin: 4px 0;
}
</style>
