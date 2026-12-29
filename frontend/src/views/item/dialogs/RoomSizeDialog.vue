<template>
  <el-dialog v-model="open" class="dialog-sm size-room-dialog" :title="$t('windowTools.sizeRoom')" append-to-body>
    <div class="size-layout">
      <div class="type-unit">
        <el-radio-group v-model="notched">
          <el-radio-button :value="false">{{ $t('windowTools.rectTool') }}</el-radio-button>
          <el-radio-button :value="true">{{ $t('windowTools.lShape') }}</el-radio-button>
        </el-radio-group>
        <el-radio-group v-model="unit" size="small" :aria-label="$t('windowTools.units')"
          ><el-radio-button :value="1">m</el-radio-button><el-radio-button :value="100">cm</el-radio-button></el-radio-group
        >
      </div>
      <div class="shape-preview">
        <svg v-if="shape.length" :viewBox="'0 0 ' + dimensions.widthRoom + ' ' + dimensions.depthRoom" aria-hidden="true">
          <polygon :points="pts(shape)" vector-effect="non-scaling-stroke" />
        </svg>
        <b v-if="shape.length">{{ polyArea(shape).toFixed(2) }} m²</b>
        <span v-else role="alert">{{ $t('windowTools.notchError') }}</span>
      </div>
      <div v-if="notched" class="notch-choose" role="group" :aria-label="$t('windowTools.cutAt')">
        <button v-for="k in ['nw', 'ne', 'sw', 'se']" :key="k" :aria-pressed="corner === k" @click="corner = k">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <polygon :points="pts(roomTemplate(20, 20, 9, 9, k))" transform="translate(2 2)" />
          </svg>
          {{ $t('windowTools.' + k) }}
        </button>
      </div>
      <div class="size-fields">
        <label v-for="field in fields" :key="field">
          {{ $t('windowTools.' + field) }} ({{ unit === 100 ? 'cm' : 'm' }})
          <el-input-number
            :model-value="dimensions[field] == null ? undefined : dimensions[field] * unit"
            @update:model-value="(v) => (dimensions[field] = v == null ? undefined : v / unit)"
            :min="0.01 * unit"
            :max="1000 * unit"
            :step="0.1 * unit"
            :precision="unit === 100 ? 1 : 3"
            :controls="false"
            inputmode="decimal"
            :aria-label="$t('windowTools.' + field)"
          />
        </label>
      </div>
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
const unit = ref(1),
  corner = ref('ne')
const dimensions = reactive({ widthRoom: 4, depthRoom: 3, notchWidth: 1.5, notchDepth: 1 })
const fields = computed(() => Object.keys(dimensions).slice(0, notched.value ? 4 : 2))
const shape = computed(() => {
  const d = dimensions
  if (fields.value.some((k) => !Number.isFinite(d[k]) || d[k] <= 0)) return []
  return roomTemplate(d.widthRoom, d.depthRoom, notched.value ? d.notchWidth : 0, notched.value ? d.notchDepth : 0, corner.value)
})
function choose() {
  if (!shape.value.length) return
  emit('choose', shape.value)
  open.value = false
}
</script>
<style scoped>
.type-unit,
.notch-choose {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  flex-wrap: wrap;
}
.notch-choose {
  margin: 0 0 14px;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
.notch-choose button {
  background: var(--color-card-2);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  display: grid;
  gap: 4px;
  justify-items: center;
  min-height: 44px;
  font: inherit;
  font-size: 12px;
  padding: 6px 0;
  color: var(--color-text-secondary);
  cursor: pointer;
}
.notch-choose button[aria-pressed='true'] {
  color: var(--color-brand);
  border-color: currentColor;
  background: rgba(var(--color-brand-rgb), 0.1);
}
.notch-choose svg {
  width: 24px;
  fill: currentColor;
}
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
  min-height: 44px;
}
.size-fields :deep(.el-input__wrapper) {
  min-height: 44px;
  padding-inline: 8px;
}
.size-fields :deep(.el-input__inner) {
  font-size: 16px;
  font-variant-numeric: tabular-nums;
}
.type-unit :deep(.el-radio-button__inner) {
  min-height: 44px;
  min-width: 44px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
@media (min-width: 540px) and (max-height: 510px) {
  :global(.el-dialog.dialog-sm.size-room-dialog) {
    width: min(94vw, 760px);
    max-width: 94vw;
  }
  .size-layout {
    display: grid;
    grid-template-columns: minmax(0, 0.9fr) minmax(0, 1.15fr);
    gap: 8px 14px;
  }
  .type-unit {
    grid-column: 1 / -1;
  }
  .size-fields {
    grid-area: 2 / 2 / 4 / 3;
    align-content: center;
    gap: 6px 12px;
  }
  .size-fields label {
    gap: 2px;
    font-size: 13px;
  }
  .shape-preview {
    min-height: 70px;
    padding: 6px 10px;
    margin: 0;
    gap: 2px;
    grid-template-columns: 1fr auto;
  }
  .shape-preview svg {
    height: 58px;
  }
  .notch-choose {
    margin: 0;
  }
  .notch-choose button {
    padding: 2px;
    gap: 0;
    line-height: 1.2;
  }
  .notch-choose svg {
    width: 21px;
  }
}
</style>
