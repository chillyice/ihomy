<template>
  <el-dialog
    v-model="visible"
    class="dialog-sm"
    append-to-body
    :title="form.id ? $t('item.editRoom') : $t('item.addRoom')"
    :close-on-click-modal="!form._geometry && !saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    :before-close="beforeClose"
    @opened="nameInput?.focus()"
  >
    <el-form label-position="top" :disabled="saving" @submit.prevent>
      <div v-if="outline.length" class="room-summary">
        <svg :viewBox="bounds" aria-hidden="true">
          <polygon :points="pts(outline)" vector-effect="non-scaling-stroke" />
        </svg>
        <div>
          <strong>{{ (polyArea(outline) / (scale * scale)).toFixed(2) }} m²</strong>
          <div>{{ extent }}</div>
          <div>{{ houseName }} · {{ form.floor }}F</div>
        </div>
        <el-button v-if="form._drawing" text type="primary" @click="resume">{{ $t('windowTools.resumeShape') }}</el-button>
      </div>
      <el-form-item v-if="!form._geometry" :label="$t('item.houseName')">
        <span v-if="form.id">{{ houseName }}</span>
        <el-select v-else v-model="form.houseId" :placeholder="$t('item.pickHouse')" style="width: 100%">
          <el-option v-for="h in houses" :key="h.id" :label="h.name" :value="h.id" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form._drawing && unplaced.length" :label="$t('windowTools.roomTarget')">
        <el-select v-model="existingId" class="room-target">
          <el-option :value="0" :label="$t('item.addRoom')" />
          <el-option
            v-for="room in unplaced"
            :key="room.id"
            :value="room.id"
            :label="[room.name, labels?.get(room.id)].filter(Boolean).join(' · ')"
          />
        </el-select>
      </el-form-item>
      <p v-if="existingId" class="room-help">{{ $t('windowTools.linkExisting') }}</p>
      <template v-else>
        <el-form-item :label="$t('item.roomName')">
          <el-input ref="nameInput" v-model="form.name" maxlength="50" :placeholder="$t('item.roomNameHint')" @keydown.enter="onEnter" />
        </el-form-item>
        <div v-if="form._drawing" class="room-presets">
          <button
            type="button"
            v-for="name in $t('windowTools.roomNames').split(/[、,]/)"
            :key="name"
            :aria-pressed="name === form.name"
            @click="form.name = name"
          >
            {{ name }}
          </button>
        </div>
        <el-form-item v-if="!form._drawing" :label="$t('item.floor')">
          <el-input-number v-model="form.floor" :min="-2147483648" :max="2147483647" :precision="0" />
        </el-form-item>
        <el-form-item :label="$t('item.note')">
          <el-input v-model="form.note" maxlength="255" @keydown.enter="onEnter" />
        </el-form-item>
      </template>
      <p v-if="failed" role="alert" class="room-failure">{{ $t('windowTools.roomSaveFailed') }}</p>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="cancel">{{ $t('common.cancel') }}</el-button>
      <el-button v-if="form._drawing" :disabled="saving" class="continue-room" @click="save(true)">{{
        $t('planStudio.continue')
      }}</el-button>
      <el-button type="primary" :loading="saving" @click="save()">{{ $t(failed ? 'common.retry' : 'common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useItemWrites, describePlanImpact } from '../itemWrites'
const writes = useItemWrites()
import { useI18n } from 'vue-i18n'
import { pts, polyArea } from '../floorPlanCanvasUtil'

const props = defineProps({
  houses: { type: Array, default: () => [] },
  rooms: { type: Array, default: () => [] },
  unplaced: { type: Array, default: () => [] },
  labels: Map,
  scale: { type: Number, default: 100 },
})
const emit = defineEmits(['saved', 'resume'])
const { t } = useI18n()
const visible = ref(false)
const nameInput = ref(null)
const form = ref({})
const saving = ref(false)
const failed = ref(false)
const existingId = ref(0)
const houseName = computed(() => props.houses.find((h) => h.id === form.value.houseId)?.name)
const outline = computed(() => JSON.parse(form.value._geometry || '[]'))
const bounds = computed(() => {
  const xs = outline.value.map((p) => p.x),
    ys = outline.value.map((p) => p.y)
  const x = Math.min(...xs),
    y = Math.min(...ys)
  return [x, y, Math.max(...xs) - x, Math.max(...ys) - y].join(' ')
})
const extent = computed(() => {
  const [, , w, h] = bounds.value.split(' ').map(Number)
  const metres = (v) => Number((v / props.scale).toFixed(3))
  return metres(w) + ' × ' + metres(h) + ' m'
})
const open = (f) => {
  if (saving.value) return
  form.value = { ...f, _sourceFloor: f.floor }
  existingId.value = f._existingId || 0
  failed.value = false
  visible.value = true
}
function resume() {
  if (saving.value) return
  visible.value = false
  emit('resume', outline.value, existingId.value, form.value.name, form.value.note)
}
function beforeClose(done) {
  if (saving.value) return
  if (form.value._drawing) resume()
  else done()
}
async function cancel() {
  if (saving.value) return
  if (form.value._drawing) {
    const confirmed = await ElMessageBox.confirm(t('windowTools.discardOutline'), t('item.editFloorPlan'), {
      confirmButtonText: t('windowTools.discardDrawing'),
      cancelButtonText: t('windowTools.keepDrawing'),
      closeOnClickModal: false,
      type: 'warning',
    }).then(
      () => true,
      () => false,
    )
    if (!confirmed) return
  }
  visible.value = false
}
function onEnter(e) {
  // 输入法确认候选词时不提交。按住回车也只响应第一次按下。
  if (e.isComposing || e.keyCode === 229 || e.defaultPrevented) return
  e.preventDefault()
  if (!e.repeat) save()
}
async function save(again = false) {
  if (saving.value || !visible.value) return
  const { id, houseId, floor, note, _geometry: geometry } = form.value
  const name = form.value.name?.trim()
  if (!houseId) return ElMessage.warning(t('item.pickHouse'))
  if (!existingId.value && !name) return ElMessage.warning(t('item.roomNameRequired'))
  if (!Number.isInteger(floor) || floor < -2147483648 || floor > 2147483647) return ElMessage.warning(t('windowTools.floorInteger'))
  saving.value = true
  failed.value = false
  try {
    const payload = { houseId, name, floor, note }
    if (geometry) payload.geometry = geometry
    if (id && form.value._sourceFloor !== floor) {
      const info = await writes.preview({
        action: 'MOVE_ROOMS',
        houseId,
        floor: form.value._sourceFloor,
        targetFloor: floor,
        roomIds: [id],
      })
      const message = [t('windowTools.moveFloorHint', { floor }), describePlanImpact(info, t), t('windowTools.noUndo')].join('\n')
      if (
        !(await ElMessageBox.confirm(message, t('windowTools.reviewChanges'), {
          type: 'warning',
          closeOnClickModal: false,
          customClass: 'item-change-review',
        }).then(
          () => true,
          () => false,
        ))
      )
        return
      payload.previewId = info.previewId
    }
    const saved = existingId.value
      ? await writes.write('drawRoom', { geometry }, existingId.value, { houseId })
      : await writes.write(id ? 'updateRoom' : 'addRoom', payload, id, { houseId })
    visible.value = false
    emit('saved', { floor, houseId, id: existingId.value || id || saved.id, drawn: !!geometry, again: again ? form.value._tool : null })
  } catch {
    failed.value = true
  } finally {
    saving.value = false
  }
}
defineExpose({ open })
</script>
<style scoped>
.room-presets {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: -6px 0 16px;
}
.room-presets button {
  border: 1px solid var(--color-border);
  background: var(--color-card-2);
  color: var(--color-text);
  border-radius: 8px;
  min-height: 32px;
  padding: 5px 10px;
  cursor: pointer;
}
.room-presets button[aria-pressed='true'] {
  color: var(--color-brand);
  border-color: currentColor;
}
.room-summary {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  border-radius: 12px;
  background: rgba(var(--color-brand-rgb), 0.07);
  margin-bottom: 16px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.room-summary svg {
  width: 53px;
  height: 48px;
  overflow: visible;
  flex-shrink: 0;
}
.room-summary polygon {
  fill: rgba(var(--color-brand-rgb), 0.14);
  stroke: var(--color-brand);
  stroke-width: 2;
}
.room-summary strong {
  font-variant-numeric: tabular-nums;
  color: var(--color-text);
  font-size: 16px;
}
.room-summary div {
  min-width: 0;
  overflow-wrap: anywhere;
}
.room-summary .el-button {
  margin-left: auto;
  padding-inline: 3px;
}
.room-help,
.room-failure {
  line-height: 1.55;
  color: var(--color-text-secondary);
}
.room-failure {
  color: var(--el-color-danger);
}
:deep(.el-dialog__footer) {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  flex-wrap: wrap;
}
:deep(.el-dialog__footer .el-button + .el-button) {
  margin: 0;
}
@media (max-width: 600px) {
  .room-presets button,
  .room-summary .el-button,
  :deep(.el-dialog__footer .el-button) {
    min-height: 44px;
  }
  .room-summary {
    gap: 7px;
    flex-wrap: wrap;
  }
  .room-summary > div {
    flex: 1;
    min-width: 94px;
  }
}
</style>
