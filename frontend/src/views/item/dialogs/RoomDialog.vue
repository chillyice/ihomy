<template>
  <el-dialog
    v-model="visible"
    class="dialog-sm"
    append-to-body
    :title="form.id ? $t('item.editRoom') : $t('item.addRoom')"
    :close-on-click-modal="!form._geometry && !saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @opened="nameInput?.focus()"
  >
    <el-form label-position="top" :disabled="saving" @submit.prevent>
      <div v-if="outline.length" class="room-summary">
        <svg :viewBox="bounds" aria-hidden="true">
          <polygon :points="pts(outline)" vector-effect="non-scaling-stroke" />
        </svg>
        <div>
          <strong>{{ (polyArea(outline) / (scale * scale)).toFixed(2) }} m²</strong>
          <div>{{ houseName }} · {{ form.floor }}F</div>
        </div>
        <el-button v-if="form._drawing" text type="primary" @click="resume">{{ $t('windowTools.resumeShape') }}</el-button>
      </div>
      <el-form-item v-if="!form._geometry" :label="$t('item.houseName')">
        <el-select v-model="form.houseId" :placeholder="$t('item.pickHouse')" style="width: 100%">
          <el-option v-for="h in houses" :key="h.id" :label="h.name" :value="h.id" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form._drawing && unplaced.length" :label="$t('windowTools.roomTarget')">
        <el-select v-model="existingId" class="room-target">
          <el-option :value="0" :label="$t('item.addRoom')" />
          <el-option v-for="room in unplaced" :key="room.id" :value="room.id" :label="room.name" />
        </el-select>
      </el-form-item>
      <p v-if="existingId" class="room-help">{{ $t('windowTools.linkExisting') }}</p>
      <template v-else>
        <el-form-item :label="$t('item.roomName')">
          <el-input ref="nameInput" v-model="form.name" maxlength="50" :placeholder="$t('item.roomNameHint')" @keydown.enter="onEnter" />
        </el-form-item>
        <el-form-item v-if="!form._drawing" :label="$t('item.floor')">
          <el-input-number v-model="form.floor" :min="-2" :max="99" :precision="0" />
        </el-form-item>
        <el-form-item :label="$t('item.note')">
          <el-input v-model="form.note" maxlength="255" @keydown.enter="onEnter" />
        </el-form-item>
      </template>
      <p v-if="failed" role="alert" class="room-failure">{{ $t('windowTools.roomSaveFailed') }}</p>
    </el-form>
    <template #footer>
      <el-button :disabled="saving" @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :loading="saving" @click="save">{{ $t(failed ? 'common.retry' : 'common.confirm') }}</el-button>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { itemApi } from '@/api'
import { useI18n } from 'vue-i18n'
import { pts, polyArea } from '../floorPlanCanvasUtil'

const props = defineProps({
  houses: { type: Array, default: () => [] },
  rooms: { type: Array, default: () => [] },
  unplaced: { type: Array, default: () => [] },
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
const priorIds = new Set()
const uncertainCreates = new Set()
const houseName = computed(() => props.houses.find((h) => h.id === form.value.houseId)?.name)
const outline = computed(() => JSON.parse(form.value._geometry || '[]'))
const bounds = computed(() => {
  const xs = outline.value.map((p) => p.x),
    ys = outline.value.map((p) => p.y)
  const x = Math.min(...xs),
    y = Math.min(...ys)
  return [x, y, Math.max(...xs) - x, Math.max(...ys) - y].join(' ')
})
const open = (f) => {
  if (saving.value) return
  priorIds.clear()
  uncertainCreates.clear()
  if (!f.id && f._geometry) {
    for (const room of props.rooms) priorIds.add(String(room.id))
  }
  form.value = { ...f }
  existingId.value = 0
  failed.value = false
  visible.value = true
}
function resume() {
  if (saving.value) return
  visible.value = false
  emit('resume', outline.value)
}
function onEnter(e) {
  // 输入法确认候选词时不提交。按住回车也只响应第一次按下。
  if (e.isComposing || e.keyCode === 229 || e.defaultPrevented) return
  e.preventDefault()
  if (!e.repeat) save()
}
function sameOutline(geometry, points) {
  try {
    const saved = JSON.parse(geometry)
    return Array.isArray(saved) && saved.length === points.length && saved.every((p, i) => p?.x === points[i].x && p?.y === points[i].y)
  } catch {
    return false
  }
}
async function createDrawnRoom(payload) {
  const key = JSON.stringify(payload)
  if (uncertainCreates.has(key)) {
    // 创建可能已提交但响应丢失。若核对请求失败，保留弹窗，不能盲目再发 POST。
    const plan = await itemApi.floorPlan(payload.houseId, payload.floor)
    const points = JSON.parse(payload.geometry)
    const matched = plan.rooms.some(
      (room) =>
        room.id != null &&
        !priorIds.has(String(room.id)) &&
        room.name === payload.name &&
        (room.note ?? '') === (payload.note ?? '') &&
        sameOutline(room.geometry, points),
    )
    if (matched) return
  }
  uncertainCreates.add(key)
  await itemApi.addRoom(payload)
}
async function save() {
  if (saving.value || !visible.value) return
  const { id, houseId, floor, note, _geometry: geometry } = form.value
  const name = form.value.name?.trim()
  if (!houseId) return ElMessage.warning(t('item.pickHouse'))
  if (!existingId.value && !name) return ElMessage.warning(t('item.roomNameRequired'))
  if (!Number.isInteger(floor)) return ElMessage.warning(t('windowTools.floorRequired'))
  saving.value = true
  failed.value = false
  try {
    if (existingId.value) {
      await itemApi.saveRoomGeometry(existingId.value, geometry)
    } else {
      const payload = { houseId, name, floor, note }
      if (geometry) payload.geometry = geometry
      if (id) await itemApi.updateRoom(id, payload)
      else if (geometry) await createDrawnRoom(payload)
      else await itemApi.addRoom(payload)
    }
    ElMessage.success(t('common.success'))
    visible.value = false
    emit('saved', { floor, houseId })
  } catch {
    failed.value = true
  } finally {
    saving.value = false
  }
}
defineExpose({ open })
</script>
<style scoped>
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
</style>
