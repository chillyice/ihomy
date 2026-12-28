<template>
  <el-dialog
    :model-value="true"
    class="dialog-md"
    :title="title"
    append-to-body
    :show-close="!busy"
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    @close="$emit('cancel')"
  >
    <el-form label-position="top" class="reshape-form" :disabled="busy" @submit.prevent>
      <el-form-item v-if="!split" :label="$t('windowTools.restoreNote')">
        <el-select v-model="retain" @change="changeRetained">
          <el-option v-for="r in draft.sources" :key="r.id" :label="r.name" :value="r.id" />
        </el-select>
        <p v-for="r in draft.sources" :key="r.id" class="original-note">{{ r.name }} · {{ r.note || '—' }}</p>
      </el-form-item>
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
        <el-input v-model="notes[i]" :placeholder="$t('windowTools.mergedNote')" maxlength="255" class="merged-note" />
      </el-form-item>
      <div v-if="split && draft.furniture.length" class="assignment">
        <strong>{{ $t('windowTools.assignedFurn') }}</strong>
        <label v-for="f in draft.furniture" :key="f.id">
          <span
            >{{ f.name }} <small v-if="f.outside">{{ $t('windowTools.assignedWarn') }}</small></span
          >
          <el-select v-model="assigned[f.id]"
            ><el-option v-for="(name, i) in names" :key="i" :label="name || String(i + 1)" :value="i"
          /></el-select>
        </label>
      </div>
      <p class="reshape-hint">{{ draft.summary }}</p>
      <p v-if="split" class="reshape-hint">{{ $t('windowTools.scatterTip') }}</p>
    </el-form>
    <p class="reshape-hint">{{ $t('windowTools.reshapeTip') }}</p>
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
const retain = ref(props.draft.sources[0].id)
const notes = ref(props.draft.targets.map((_, i) => props.draft.sources[i]?.note ?? ''))
const assigned = ref(Object.fromEntries(props.draft.furniture.map((f) => [f.id, f.assigned])))
function changeRetained(id) {
  notes.value[0] = props.draft.sources.find((s) => s.id === id)?.note || ''
}
const bounds = computed(() => {
  const { minX, minY, maxX, maxY } = polyBBox(props.draft.targets.flatMap((r) => r.poly))
  return [minX, minY, maxX - minX, maxY - minY].join(' ')
})
function confirm() {
  emit('confirm', {
    targets: props.draft.targets.map(({ poly }, i) => ({
      name: names.value[i].trim(),
      geometry: JSON.stringify(poly),
      note: notes.value[i],
    })),
    retain: retain.value,
    assignments: assigned.value,
  })
}
</script>
<style scoped>
.original-note {
  margin: 4px 0 0;
  width: 100%;
  line-height: 1.55;
  overflow-wrap: anywhere;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.merged-note {
  margin-top: 7px;
}
.assignment {
  display: grid;
  gap: 8px;
  max-height: 24dvh;
  overflow: auto;
  overscroll-behavior: contain;
}
.assignment label {
  display: grid;
  align-items: center;
  gap: 8px;
  grid-template-columns: 1fr minmax(0, 1fr);
}
.assignment span {
  min-width: 0;
  overflow-wrap: anywhere;
}
.assignment small {
  display: block;
  color: var(--el-color-warning);
}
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
