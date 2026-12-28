<template>
  <el-dialog v-model="open" class="dialog-sm" :title="$t('windowTools.sizeRoom')" append-to-body>
    <el-radio-group v-model="notched">
      <el-radio-button :value="false">{{ $t('windowTools.rectTool') }}</el-radio-button>
      <el-radio-button :value="true">{{ $t('windowTools.lShape') }}</el-radio-button>
    </el-radio-group>
    <div class="shape-preview">
      <svg v-if="shape.length" :viewBox="'0 0 ' + dimensions.widthRoom + ' ' + dimensions.depthRoom" aria-hidden="true">
        <polygon :points="pts(shape)" vector-effect="non-scaling-stroke" />
      </svg>
      <b v-if="shape.length">{{ polyArea(shape).toFixed(2) }} m²</b>
      <span v-else role="alert">{{ $t('windowTools.notchError') }}</span>
    </div>
    <div class="size-fields">
      <label v-for="field in fields" :key="field">
        {{ $t('windowTools.' + field) }} (m)
        <el-input-number
          v-model="dimensions[field]"
          :min="0.01"
          :step="0.1"
          :precision="2"
          controls-position="right"
          :aria-label="$t('windowTools.' + field)"
        />
      </label>
    </div>
    <template #footer>
      <el-button @click="open = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="!shape.length" @click="choose">{{ $t('windowTools.placeShape') }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref, reactive } from 'vue'
import { roomTemplate } from '../roomDraft'
import { pts, polyArea } from '../floorPlanCanvasUtil'
const open = defineModel({ type: Boolean })
const emit = defineEmits(['choose'])
const notched = ref(false)
const dimensions = reactive({ widthRoom: 4, depthRoom: 3, notchWidth: 1.5, notchDepth: 1 })
const fields = computed(() => Object.keys(dimensions).slice(0, notched.value ? 4 : 2))
const shape = computed(() => {
  const d = dimensions
  if (fields.value.some((k) => !Number.isFinite(d[k]) || d[k] <= 0)) return []
  return roomTemplate(d.widthRoom, d.depthRoom, notched.value ? d.notchWidth : 0, notched.value ? d.notchDepth : 0)
})
function choose() {
  if (!shape.value.length) return
  emit('choose', shape.value)
  open.value = false
}
</script>
<style scoped>
.shape-preview {
  display: grid;
  place-items: center;
  gap: 8px;
  background: rgba(var(--color-brand-rgb), 0.06);
  border-radius: 12px;
  padding: 16px;
  margin: 16px 0;
  color: var(--color-brand);
  min-height: 144px;
}
.shape-preview svg {
  width: 100%;
  height: 100px;
  overflow: visible;
}
.shape-preview polygon {
  stroke: currentColor;
  stroke-width: 2;
  fill: rgba(var(--color-brand-rgb), 0.14);
}
.size-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.size-fields label {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 6px;
}
.size-fields .el-input-number {
  width: 100%;
}
</style>
