<template>
  <div class="gear-preview" aria-live="polite">
    <div v-if="failed" class="gear-unavailable">
      {{ $t('games.homestead.compareGear.' + failed) }}
      <button type="button" class="hs-mini" @click="retry++">{{ $t('common.retry') }}</button>
    </div>
    <p v-else-if="!snapshot">{{ $t('common.loading') }}</p>
    <GearChanges v-else :snapshot="snapshot" :skills="skills" :sets="sets" />
  </div>
</template>

<script setup>
import { ref, shallowRef, watch } from 'vue'
import { homesteadApi } from '@/api'
import GearChanges from './GearChanges.vue'

const props = defineProps({
  candidate: { type: Object, required: true },
  current: Object,
  tool: Object,
  slotCode: { type: String, required: true },
  skills: { type: Array, required: true },
  sets: { type: Array, required: true },
  outfit: { type: String, required: true },
})
const snapshot = shallowRef(null)
const failed = ref('')
const retry = ref(0)
// 快照轮询会重建物品对象。只在换件、切槽、强化/洗练等影响比较的变化后请求，迟到的试穿结果直接丢弃。
watch(
  [
    () => props.candidate.id,
    () => props.slotCode,
    () => props.outfit,
    () => props.candidate.enhance,
    () => props.candidate.quality,
    () => props.candidate.workText,
    () => props.candidate.attrsText,
    () => props.candidate.power,
    retry,
  ],
  async ([id, slot], _, onCleanup) => {
    let valid = true
    onCleanup(() => {
      valid = false
    })
    snapshot.value = null
    failed.value = ''
    if (!id || !slot) return
    try {
      const data = await homesteadApi.previewWear(id, slot)
      if (!valid) return
      if (!data?.before || !data?.after || data.slot !== slot || data.gearId !== id) {
        failed.value = 'failed'
      } else if ((data.currentId || 0) !== (props.current?.id || 0) || (data.currentTool || '') !== (props.tool?.code || '')) {
        failed.value = 'changed'
      } else snapshot.value = data
    } catch {
      if (valid) failed.value = 'failed'
    }
  },
  { immediate: true },
)
</script>
<style scoped>
.gear-preview {
  min-width: 0;
}
.gear-unavailable {
  display: flex;
  align-items: center;
  gap: 6px;
}
</style>
