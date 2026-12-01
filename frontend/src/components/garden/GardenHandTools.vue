<template>
  <div ref="bench" class="hand-bench" tabindex="-1">
    <p class="bench-title">{{ t('garden.bench.title') }}</p>
    <template v-if="tool">
      <p class="bench-hint" aria-live="polite">{{ t(held ? 'garden.bench.placing' : 'garden.bench.pick') }}</p>
      <div class="work-area">
        <button
          ref="source"
          type="button"
          class="implement"
          :aria-pressed="held"
          :disabled="disabled"
          @pointerdown="startDrag"
          @click="pick"
        >
          <el-icon aria-hidden="true"><component :is="icons[tool]" /></el-icon>
          {{ t('garden.bench.tools.' + tool) }}
        </button>
        <span aria-hidden="true">→</span>
        <button ref="target" type="button" class="destination" :class="{ hovering }" :disabled="disabled || !held" @click="place">
          <el-icon aria-hidden="true"><Aim /></el-icon>
          {{ t('garden.bench.targets.' + destination) }}
        </button>
      </div>
      <button v-if="held" type="button" class="return-tool" @click="cancel">{{ t('garden.bench.putBack') }}</button>
    </template>
    <p v-else class="bench-hint">{{ t(readOnly ? 'garden.book.visiting' : 'garden.bench.idle') }}</p>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Aim, Box, Brush, Cherry, Grid, Pouring, Scissor, Sunny } from '@element-plus/icons-vue'

const props = defineProps({ tool: String, destination: String, turn: String, disabled: Boolean, readOnly: Boolean })
const emit = defineEmits(['place'])
const { t } = useI18n()
const icons = {
  pebbles: Box,
  liner: Grid,
  soil: Box,
  rake: Brush,
  seed: Cherry,
  cover: Brush,
  water: Pouring,
  harvest: Scissor,
  sun: Sunny,
}
const source = ref(null)
const bench = ref(null)
const target = ref(null)
const held = ref(false)
const hovering = ref(false)
let drag = null
let suppressClick = false

function pick(event) {
  if (props.disabled || props.readOnly || (event.detail && suppressClick)) return
  held.value = true
  if (!event.detail) nextTick(() => target.value?.focus())
}
function stopDrag() {
  drag = null
  hovering.value = false
  window.removeEventListener('pointermove', moveDrag)
  window.removeEventListener('pointerup', endDrag)
  window.removeEventListener('pointercancel', reset)
  window.removeEventListener('blur', reset)
}
function reset() {
  stopDrag()
  held.value = false
}
function cancel() {
  if (!held.value && !drag) return false
  suppressClick = true
  reset()
  source.value?.focus()
  return true
}
function place() {
  if (!held.value || props.disabled || props.readOnly) return
  reset()
  emit('place', props.turn)
  nextTick(() => source.value?.focus({ preventScroll: true }))
}
function startDrag(event) {
  if (!event.isPrimary || event.button !== 0 || props.disabled || props.readOnly) return
  stopDrag()
  suppressClick = false
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY, moved: false }
  window.addEventListener('pointermove', moveDrag)
  window.addEventListener('pointerup', endDrag)
  window.addEventListener('pointercancel', reset)
  window.addEventListener('blur', reset)
}
function onTarget(event) {
  const rect = target.value?.getBoundingClientRect()
  return rect && event.clientX >= rect.left && event.clientX <= rect.right && event.clientY >= rect.top && event.clientY <= rect.bottom
}
function moveDrag(event) {
  if (event.pointerId !== drag?.id) return
  if (!drag.moved && Math.hypot(event.clientX - drag.x, event.clientY - drag.y) < 5) return
  drag.moved = true
  held.value = true
  hovering.value = onTarget(event)
}
function endDrag(event) {
  if (event.pointerId !== drag?.id) return
  if (!drag.moved) return stopDrag()
  suppressClick = true
  if (onTarget(event)) place()
  else reset()
}
watch([() => props.turn, () => props.disabled, () => props.readOnly], reset)
onBeforeUnmount(stopDrag)
defineExpose({ cancel, focus: () => (source.value || bench.value)?.focus({ preventScroll: true }) })
</script>

<style scoped>
.hand-bench {
  padding: clamp(14px, 4vw, 26px);
  color: #3e4c39;
  background: #e8ebd9;
}
.bench-title {
  margin: 0 0 4px;
  font-size: 19px;
  font-weight: 650;
}
.bench-hint {
  margin: 0;
  font-size: 14px;
}
.work-area {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}
.work-area button {
  display: grid;
  place-content: center;
  gap: 5px;
  justify-items: center;
  min-height: 76px;
  padding: 8px;
  border-radius: 9px;
  color: #483f32;
  font: inherit;
  background: #faf4e3;
  border: 1px solid #a7987a;
  cursor: pointer;
}
.work-area .el-icon {
  font-size: 26px;
}
.implement {
  touch-action: none;
  user-select: none;
}
.work-area .destination {
  border-style: dashed;
}
.work-area .destination:disabled {
  opacity: 0.7;
  cursor: default;
}
.work-area [aria-pressed='true'],
.work-area .hovering {
  outline: 2px solid #50664a;
  background: #f0f3e5;
}
.return-tool {
  padding: 8px 0;
  border: 0;
  color: inherit;
  background: transparent;
  text-decoration: underline;
  font: inherit;
  cursor: pointer;
}
button:focus-visible {
  outline: 3px solid #44603d;
  outline-offset: 3px;
}
</style>
