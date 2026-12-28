<template>
  <el-dialog
    v-model="visible"
    append-to-body
    :title="$t('windowTools.placePin')"
    width="min(94vw,480px)"
    class="pin-dialog"
    :close-on-click-modal="false"
  >
    <div v-loading="busy">
      <div class="pin-location">
        {{ room?.floor }}F · {{ room?.name }} <template v-if="furniture">› {{ furniture.name }}</template>
      </div>
      <div v-if="frame" class="pin-wrap">
        <svg
          ref="board"
          class="pin-stage"
          :viewBox="viewBox"
          role="application"
          tabindex="0"
          :aria-label="$t('windowTools.pinHint')"
          @click="choose"
          @keydown="keyboard"
        >
          <polygon :points="pts(frame.poly)" vector-effect="non-scaling-stroke" />
          <g
            v-if="point"
            :transform="'translate(' + point.x + ',' + point.y + ') scale(' + unit + ')'"
            class="pin-cross"
            :class="{ 'is-reference': !touched, 'is-invalid': !valid }"
          >
            <path d="M-19 0H19M0 -19V19" />
            <circle r="9" />
            <circle v-if="touched" r="3" class="dot" />
          </g>
        </svg>
        <div role="status" class="pin-legend">
          <span v-if="!valid && point" class="pin-error">{{ $t('windowTools.pinOutside') }}</span>
          <span v-else-if="reference && !touched">{{ $t('windowTools.legacyPin') }}</span>
          <span v-else>{{ $t('windowTools.pinHint') }}</span>
        </div>
        <NudgePad @move="move" />
        <div class="pin-values">
          <label v-for="axis in ['x', 'y']" :key="axis"
            >{{ $t(axis === 'x' ? 'windowTools.fromLeft' : 'windowTools.fromTop') }}
            <el-input-number
              :model-value="point ? (point[axis] - frame[axis]) / scale : undefined"
              :min="0"
              :max="(axis === 'x' ? frame.w : frame.h) / scale"
              :precision="3"
              :controls="false"
              :step="0.01"
              inputmode="decimal"
              @change="numberAt(axis, $event)"
            />
          </label>
        </div>
      </div>
      <p v-else-if="!busy" class="pin-unavailable">{{ $t('windowTools.pinUnavailable') }}</p>
    </div>
    <template #footer>
      <el-button @click="visible = false">{{ $t('common.cancel') }}</el-button>
      <el-button type="primary" :disabled="busy || !valid" @click="save">{{ $t('windowTools.pinUse') }}</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, onBeforeUnmount } from 'vue'
import { itemApi } from '@/api'
import { sameId, markerFrame, pinOn, relativePoint, isManual } from '../itemLocation'
import { pts } from '../floorPlanCanvasUtil'
import NudgePad from '../NudgePad.vue'
const emit = defineEmits(['save'])
const visible = ref(false),
  busy = ref(false),
  board = ref(null),
  scale = ref(100),
  point = ref(null),
  room = ref(),
  furniture = ref(),
  touched = ref(false),
  reference = ref(false)
const frame = computed(() => markerFrame(room.value, furniture.value))
const valid = computed(() => relativePoint(frame.value, point.value))
const unit = computed(() => Math.max(frame.value.w / 300, frame.value.h / 200))
const viewBox = computed(() => {
  const { x, y, w, h } = frame.value,
    pad = unit.value * 22
  return [x - pad, y - pad, w + 2 * pad, h + 2 * pad].join(' ')
})
let seq = 0,
  version
async function open(item, origin) {
  const n = ++seq
  room.value = null
  furniture.value = null
  point.value = null
  visible.value = true
  busy.value = true
  try {
    const data = await itemApi.floorPlan(origin.houseId, origin.floor)
    if (n !== seq || !visible.value) return
    const r = data.rooms.find((o) => sameId(o.id, origin.id))
    const f = item.furnitureId != null ? data.furnitures.find((o) => sameId(o.id, item.furnitureId) && sameId(o.roomId, origin.id)) : null
    if (!r || (item.furnitureId != null && !f)) return
    room.value = r
    furniture.value = f
    version = data.planVersion
    scale.value = data.scale || 100
    const old = pinOn(frame.value, item)
    reference.value = !!old && !isManual(item) && !(Number(item.relX) === 0.5 && Number(item.relY) === 0.5)
    touched.value = isManual(item) && !!old
    point.value = reference.value || touched.value ? old : null
  } catch {
    room.value = null
  } finally {
    if (n === seq) busy.value = false
  }
}
function setPoint(p) {
  point.value = p
  touched.value = true
}
function choose(e) {
  if (!board.value) return
  const p = new DOMPoint(e.clientX, e.clientY).matrixTransform(board.value.getScreenCTM().inverse())
  setPoint({ x: p.x, y: p.y })
}
function move(dx, dy) {
  const p = point.value ?? frame.value.center
  setPoint({ x: p.x + (dx * scale.value) / 100, y: p.y + (dy * scale.value) / 100 })
}
function keyboard(e) {
  const delta = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0] }[e.key]
  if (delta) {
    e.preventDefault()
    move(...delta)
  }
  if (e.key === 'Enter' && valid.value) save()
}
function numberAt(axis, value) {
  if (value == null) return
  setPoint({ ...(point.value ?? frame.value.center), [axis]: frame.value[axis] + value * scale.value })
}
function save() {
  if (valid.value) {
    emit('save', { ...valid.value, markSource: 'MANUAL' }, version)
    visible.value = false
  }
}
defineExpose({ open })
onBeforeUnmount(() => seq++)
</script>
<style scoped>
.pin-stage {
  display: block;
  width: 100%;
  height: min(32dvh, 290px);
  min-height: 130px;
  border-radius: 12px;
  background-color: #f7f2e9;
  background-image: radial-gradient(#9b8e8038 1px, transparent 1px);
  background-size: 16px 16px;
  cursor: crosshair;
  touch-action: manipulation;
}
.pin-stage:focus-visible {
  outline: 2px solid var(--color-brand);
}
.pin-stage polygon {
  stroke: #5d7169;
  stroke-width: 2;
  fill: #dce7dc;
}
.pin-cross {
  fill: #fff;
  stroke: #206858;
  stroke-width: 2.4;
}
.pin-cross .dot {
  fill: #206858;
}
.pin-cross.is-reference {
  stroke: #86704e;
  stroke-dasharray: 4 3;
  fill: none;
}
.pin-cross.is-invalid {
  stroke: #b64133;
}
.pin-values {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}
.pin-values label {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.pin-values :deep(.el-input-number) {
  width: 100%;
  margin-top: 5px;
}
.pin-location {
  font-weight: 600;
  overflow-wrap: anywhere;
  margin-bottom: 10px;
}
.pin-wrap {
  display: grid;
  gap: 12px;
}
.pin-legend {
  font-size: 13px;
  line-height: 1.55;
  color: var(--color-text-secondary);
}
.pin-error {
  color: var(--el-color-danger);
}
.pin-unavailable {
  font-size: 14px;
  min-height: 80px;
  padding: 12px 0;
}
</style>
