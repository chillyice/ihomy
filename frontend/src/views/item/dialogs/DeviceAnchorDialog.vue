<template>
  <el-dialog
    v-model="open"
    :title="$t('planStudio.bind')"
    append-to-body
    width="min(560px, 96vw)"
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    @closed="reset"
  >
    <div class="anchor-fields">
      <label
        >{{ $t('planStudio.chooseDevice') }}
        <el-select v-model="deviceId" filterable :disabled="busy" @change="pickDevice">
          <el-option
            v-for="d in choices"
            :key="d.id"
            :value="d.id"
            :label="
              [d.name, d.entityId, d.review ? $t('planStudio.checkBinding') : d.houseId ? $t('planStudio.bound') : '']
                .filter(Boolean)
                .join(' · ')
            "
          />
        </el-select>
      </label>
      <div class="anchor-row">
        <label
          >{{ $t('planStudio.chooseRoom') }}
          <el-select v-model="roomId" :disabled="busy" @change="resetPoint">
            <el-option v-for="(r, i) in rooms" :key="r.id" :value="r.id" :label="i + 1 + ' · ' + r.name" />
          </el-select>
        </label>
        <label
          >{{ $t('planStudio.installHeight') }} (m)
          <el-input-number
            v-model="height"
            :min="0"
            :max="12"
            :step="0.1"
            :precision="2"
            :controls="false"
            :disabled="busy"
            inputmode="decimal"
          />
        </label>
      </div>
      <svg
        ref="map"
        :viewBox="viewBox"
        role="application"
        tabindex="0"
        :aria-label="$t('planStudio.placePin')"
        @click="click"
        @keydown="step"
      >
        <g v-for="(r, i) in rooms" :key="r.id">
          <polygon
            :points="r.poly.map((p) => p.x + ',' + p.y).join(' ')"
            :class="{ selected: idEqual(r.id, roomId) }"
            vector-effect="non-scaling-stroke"
          />
          <text :x="r.frame.center.x" :y="r.frame.center.y" :font-size="radius * 1.6" text-anchor="middle" dominant-baseline="central">
            {{ i + 1 }}
          </text>
        </g>
        <circle v-if="point" :cx="point.x" :cy="point.y" :r="radius" vector-effect="non-scaling-stroke" />
      </svg>
      <p role="status" :class="{ warn: outside || changed }">
        {{ changed ? $t('planStudio.linkLost') : outside ? $t('planStudio.outside') : $t('planStudio.placePin') }}
      </p>
      <el-button v-if="changed && device" :disabled="busy" @click="pickDevice">{{ $t('common.retry') }}</el-button>
      <p v-if="device">
        {{ device.name }} · {{ device.entityId }} · {{ device.state }} <span v-if="device.houseId"> · {{ $t('planStudio.replaced') }}</span>
      </p>
    </div>
    <template #footer>
      <div class="anchor-actions">
        <el-button v-if="idEqual(device?.houseId, plan.houseId)" :disabled="busy || changed" type="danger" text @click="save(true)">{{
          $t('planStudio.unbind')
        }}</el-button>
        <el-button :disabled="busy" @click="open = false">{{ $t('common.cancel') }}</el-button>
        <el-button :disabled="!canSave" :loading="busy" type="primary" @click="save(false)">{{ $t('planStudio.binding') }}</el-button>
      </div>
    </template>
  </el-dialog>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, ElMessageBox } from 'element-plus'
import { insideOrOn } from '../floorPlanCanvasUtil'
import { markerFrame } from '../itemLocation'
import { outlineOf } from '../planEdit'
import { localRatio } from '../roomDesign'
import { idEqual } from '../usePlanDevices'
const props = defineProps({ plan: Object, choices: Array, devices: Array, busy: Boolean, bind: Function })
const { t } = useI18n()
const open = ref(false),
  map = ref(null),
  height = ref(2.4),
  point = ref(null),
  roomId = ref(null),
  deviceId = ref(null),
  outside = ref(false)
const selectedRevision = ref(null)
const changed = computed(
  () =>
    !!device.value &&
    !!selectedRevision.value &&
    (!idEqual(selectedRevision.value.anchor, device.value.anchorVersion) || !idEqual(selectedRevision.value.plan, props.plan.planVersion)),
)
const rooms = computed(() => props.plan.rooms.map((r) => ({ ...r, poly: outlineOf(r), frame: markerFrame(r) })).filter((r) => r.frame))
const room = computed(() => rooms.value.find((r) => idEqual(r.id, roomId.value)))
const device = computed(() => props.choices.find((d) => idEqual(d.id, deviceId.value)))
const box = computed(() => {
  const all = rooms.value.flatMap((r) => r.poly)
  if (!all.length) return [0, 0, 1, 1]
  const x = all.map((p) => p.x),
    y = all.map((p) => p.y)
  return [Math.min(...x), Math.min(...y), Math.max(...x) - Math.min(...x), Math.max(...y) - Math.min(...y)]
})
const radius = computed(() => Math.max(box.value[2], box.value[3]) * 0.024)
const viewBox = computed(() => box.value.map((n, i) => n + (i < 2 ? -2 : 4) * radius.value).join(' '))
const canSave = computed(
  () =>
    !changed.value &&
    !props.busy &&
    device.value &&
    room.value &&
    Number.isFinite(height.value) &&
    point.value &&
    !outside.value &&
    insideOrOn(point.value, room.value.poly),
)
function resetPoint() {
  point.value = null
  outside.value = false
}
function reset() {
  deviceId.value = roomId.value = selectedRevision.value = null
  resetPoint()
}
function pickDevice() {
  selectedRevision.value = device.value ? { anchor: device.value.anchorVersion, plan: props.plan.planVersion } : null
  const row = props.devices.find((d) => idEqual(d.id, deviceId.value))
  roomId.value = row?.roomId ?? (rooms.value.length === 1 ? rooms.value[0].id : null)
  height.value = row?.height ?? (device.value?.domain === 'light' ? 2.4 : 1.2)
  outside.value = false
  const f = room.value?.frame
  point.value = row && f ? { x: f.x + f.w * row.x, y: f.y + f.h * row.y } : null
}
function show(id) {
  reset()
  deviceId.value = props.choices.find((d) => idEqual(d.id, id))?.id ?? null
  pickDevice()
  open.value = true
}
defineExpose({ show })
watch(device, (d) => {
  if (!d && open.value && deviceId.value != null) reset()
})
function select(p) {
  if (props.busy) return
  if (!room.value) {
    const at = rooms.value.filter((r) => insideOrOn(p, r.poly))
    if (at.length === 1) roomId.value = at[0].id
  }
  outside.value = !room.value || !insideOrOn(p, room.value.poly)
  point.value = outside.value ? null : { x: p.x, y: p.y }
}
function click(e) {
  const svg = map.value,
    ctm = svg.getScreenCTM()
  if (ctm) select(new DOMPoint(e.clientX, e.clientY).matrixTransform(ctm.inverse()))
}
function step(e) {
  const dir = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0], Enter: [0, 0] }[e.key]
  if (!dir || !room.value) return
  e.preventDefault()
  const p = point.value ?? room.value.frame.center,
    k = props.plan.scale * (e.shiftKey ? 0.1 : 0.01)
  select({ x: p.x + k * dir[0], y: p.y + k * dir[1] })
}
async function save(remove) {
  if (!device.value || props.busy || changed.value || (!remove && !canSave.value)) return
  const d = device.value
  if (remove)
    try {
      await ElMessageBox.confirm(d.name + ' · ' + d.entityId, t('planStudio.unbind'), { type: 'warning' })
    } catch {
      return
    }
  if (!open.value || changed.value || !idEqual(d.id, deviceId.value)) return
  const data = remove
    ? { remove: true }
    : { remove: false, roomId: roomId.value, height: height.value, ...localRatio(room.value.poly, point.value) }
  if (await props.bind(d, data)) {
    open.value = false
    ElMessage.success(t(remove ? 'planStudio.unbound' : 'planStudio.updated'))
  } else if (open.value && !changed.value) ElMessage.warning(t('planStudio.notBound'))
}
</script>
<style scoped>
.anchor-fields,
.anchor-fields label {
  display: grid;
  gap: 8px;
  min-width: 0;
}
.anchor-fields {
  max-height: 60dvh;
  overflow: auto;
  overscroll-behavior: contain;
}
.anchor-row {
  display: grid;
  gap: 12px;
  grid-template-columns: minmax(0, 1fr) minmax(96px, 0.55fr);
}
.anchor-row :deep(.el-input-number) {
  width: 100%;
}
.anchor-fields svg {
  width: 100%;
  height: clamp(135px, 28dvh, 295px);
  background: var(--color-line);
  border-radius: 14px;
  cursor: crosshair;
}
.anchor-fields polygon {
  fill: var(--color-card);
  stroke: var(--color-text);
  stroke-width: 2;
}
.anchor-fields .selected {
  fill: color-mix(in srgb, var(--color-brand) 25%, var(--color-card));
  stroke: var(--color-brand);
  stroke-width: 4;
}
.anchor-fields circle {
  fill: var(--color-brand);
  stroke: var(--color-card);
  stroke-width: 3;
}
.anchor-fields text {
  fill: var(--color-text);
}
.anchor-fields p {
  margin: 0;
  overflow-wrap: anywhere;
}
.anchor-actions {
  display: flex;
  flex-flow: row wrap;
  gap: 6px;
  justify-content: flex-end;
}
.anchor-actions :deep(.el-button) {
  margin: 0;
  min-height: 44px;
}
@media (max-width: 760px), (pointer: coarse) {
  .anchor-fields :deep(.el-select__wrapper),
  .anchor-fields :deep(.el-input__wrapper),
  .anchor-fields :deep(.el-input-number) {
    min-height: 44px;
  }
  .anchor-actions :deep(.el-button) {
    padding-inline: 10px;
  }
}
@media (max-height: 500px) {
  .anchor-fields {
    max-height: 43dvh;
  }
}
.warn {
  color: var(--el-color-danger);
}
</style>
