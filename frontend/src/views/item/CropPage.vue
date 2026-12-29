<template>
  <div
    ref="stage"
    class="crop-stage"
    :class="{ cropping: enabled }"
    @pointerdown="start"
    @pointermove="move"
    @pointerup="end"
    @pointercancel="end"
    @lostpointercapture="end"
  >
    <img ref="source" :src="url" :alt="$t('windowTools.bgPreview')" draggable="false" @load="readSize" />
    <div v-if="enabled" class="crop-box" :style="style" tabindex="0" role="group" :aria-label="$t('planStudio.cropHint')" @keydown="nudge">
      <button
        v-for="k in ['nw', 'ne', 'se', 'sw']"
        :key="k"
        type="button"
        class="crop-handle"
        :class="k"
        :data-corner="k"
        :aria-label="$t('windowTools.' + k)"
        @keydown.stop="nudge($event, k)"
      ></button>
      <output>{{ pixels.w }} × {{ pixels.h }}</output>
    </div>
  </div>
</template>
<script setup>
import { computed, ref, onBeforeUnmount } from 'vue'
import { stretchCrop, zoomCrop, cropPixels } from './planCrop'
const props = defineProps({ url: String, enabled: Boolean })
const crop = defineModel({ required: true })
const stage = ref(null),
  source = ref(null),
  width = ref(1),
  height = ref(1)
function readSize() {
  width.value = source.value.naturalWidth
  height.value = source.value.naturalHeight
}
const pixels = computed(() => cropPixels(crop.value, width.value, height.value))
const style = computed(() => {
  const b = crop.value
  return { left: b.x * 100 + '%', top: b.y * 100 + '%', width: b.w * 100 + '%', height: b.h * 100 + '%' }
})
const contacts = new Map()
let gesture = null
const distance = () => {
  const [a, b] = contacts.values()
  return Math.max(1, Math.hypot(a.x - b.x, a.y - b.y))
}
function start(e) {
  if (!props.enabled || e.button !== 0 || contacts.size >= 2) return
  contacts.set(e.pointerId, { x: e.clientX, y: e.clientY })
  const bounds = stage.value.getBoundingClientRect()
  const [a, b] = contacts.values()
  gesture = { bounds, box: crop.value, handle: e.target.dataset.corner, point: a }
  if (b) {
    gesture.distance = distance()
    gesture.focus = { x: ((a.x + b.x) / 2 - bounds.left) / bounds.width, y: ((a.y + b.y) / 2 - bounds.top) / bounds.height }
  }
}
function move(e) {
  if (!gesture || !contacts.has(e.pointerId)) return
  const { point, box, bounds, handle, focus } = gesture
  const x = e.clientX - point.x,
    y = e.clientY - point.y
  if (!focus && Math.hypot(x, y) < 4 && !gesture.moving) return
  if (!stage.value.hasPointerCapture(e.pointerId)) stage.value.setPointerCapture(e.pointerId)
  gesture.moving = true
  contacts.set(e.pointerId, { x: e.clientX, y: e.clientY })
  crop.value = focus ? zoomCrop(box, gesture.distance / distance(), focus) : stretchCrop(box, handle, x / bounds.width, y / bounds.height)
}
function end(e) {
  if (!contacts.has(e.pointerId)) return
  if (e.type === 'pointercancel' && gesture) crop.value = gesture.box
  contacts.clear()
  gesture = null
}
function nudge(e, k = '') {
  const d = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key]
  if (!d) return
  e.preventDefault()
  crop.value = stretchCrop(crop.value, k, (d[0] * (e.shiftKey ? 10 : 1)) / width.value, (d[1] * (e.shiftKey ? 10 : 1)) / height.value)
}
onBeforeUnmount(() => contacts.clear())
</script>
<style scoped>
.crop-stage {
  position: relative;
  max-width: 100%;
  user-select: none;
  line-height: 0;
}
.crop-stage img {
  width: auto;
  height: auto;
  max-height: min(38dvh, 380px);
  max-width: 100%;
  display: block;
  object-fit: contain;
  pointer-events: none;
}
.cropping {
  touch-action: none;
}
.crop-box {
  position: absolute;
  border: 2px solid #00a986;
  box-shadow: 0 0 0 700px #141c1a8c;
  cursor: move;
  touch-action: none;
}
.crop-box output {
  position: absolute;
  bottom: 2px;
  left: 50%;
  transform: translateX(-50%);
  white-space: nowrap;
  border-radius: 4px;
  padding: 4px;
  background: #1a493b;
  color: #fff;
  font-size: 12px;
  line-height: 1.2;
  pointer-events: none;
}
.crop-handle {
  position: absolute;
  display: grid;
  place-items: center;
  min-width: 44px;
  min-height: 44px;
  padding: 0;
  border: 0;
  background: transparent;
  touch-action: none;
}
.crop-handle:before {
  content: '';
  background: #09765a;
  width: 13px;
  height: 13px;
  border: 2px solid white;
  border-radius: 50%;
  pointer-events: none;
}
.nw {
  left: -22px;
  top: -22px;
  cursor: nw-resize;
}
.sw {
  left: -22px;
  bottom: -22px;
  cursor: sw-resize;
}
.ne {
  right: -22px;
  top: -22px;
  cursor: ne-resize;
}
.se {
  right: -22px;
  bottom: -22px;
  cursor: se-resize;
}
</style>
