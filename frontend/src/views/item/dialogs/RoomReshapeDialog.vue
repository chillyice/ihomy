<template>
  <el-dialog
    :model-value="true"
    class="dialog-sm"
    :title="title"
    append-to-body
    :show-close="!busy"
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    @close="$emit('cancel')"
  >
    <el-form label-position="top" class="reshape-form" :disabled="busy" @submit.prevent>
      <el-form-item v-for="(target, i) in draft.targets" :key="i" :label="$t(i ? 'windowTools.otherName' : 'windowTools.targetName')">
        <div class="reshape-row">
          <svg :viewBox="bounds" aria-hidden="true">
            <polygon
              v-for="(part, j) in draft.targets"
              :key="j"
              :points="pts(part.poly)"
              :class="{ active: i === j }"
              vector-effect="non-scaling-stroke"
            />
          </svg>
          <el-input v-model="names[i]" maxlength="50" clearable />
          <strong>{{ (polyArea(target.poly) / scale ** 2).toFixed(2) }} m²</strong>
        </div>
      </el-form-item>
    </el-form>
    <p class="reshape-hint">{{ $t(split ? 'windowTools.splitConfirm' : 'windowTools.mergeConfirm') }}</p>
    <template #footer>
      <el-button :disabled="busy" @click="$emit('cancel')">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="busy" :disabled="names.some((n) => !n.trim())" @click="confirm">{{ title }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { polyBBox } from '@/utils/floorPlanGeom'
import { polyArea, pts } from '../floorPlanCanvasUtil'

const props = defineProps({ draft: { type: Object, required: true }, scale: { type: Number, required: true }, busy: Boolean })
const emit = defineEmits(['confirm', 'cancel'])
const { t } = useI18n()
const split = props.draft.targets.length === 2
const title = computed(() => t(split ? 'windowTools.splitRoom' : 'windowTools.mergeRooms'))
const names = ref(props.draft.targets.map((r) => r.name))
const bounds = computed(() => {
  const { minX, minY, maxX, maxY } = polyBBox(props.draft.targets.flatMap((r) => r.poly))
  return [minX, minY, maxX - minX, maxY - minY].join(' ')
})
function confirm() {
  emit(
    'confirm',
    props.draft.targets.map(({ poly }, i) => ({ name: names.value[i].trim(), geometry: JSON.stringify(poly) })),
  )
}
</script>
<style scoped>
.reshape-row {
  width: 100%;
  display: grid;
  grid-template-columns: 52px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
}
.reshape-row svg {
  width: 50px;
  height: 40px;
  overflow: visible;
}
.reshape-row polygon {
  fill: var(--color-bg);
  stroke: var(--color-border);
}
.reshape-row .active {
  fill: rgba(var(--color-brand-rgb), 0.25);
  stroke: var(--color-brand);
  stroke-width: 2;
}
.reshape-row strong {
  font-variant-numeric: tabular-nums;
  font-size: 13px;
}
.reshape-hint {
  margin: 0;
  line-height: 1.6;
  color: var(--color-text-secondary);
}
</style>
