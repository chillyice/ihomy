<template>
  <div class="fp-thumb" :class="{ 'is-collapsed': thumbCollapsed }" :style="thumbStyle">
    <button
      type="button"
      class="fp-thumb-drag"
      :style="{ height: `${thumbFrame.grip}px` }"
      :aria-expanded="!thumbCollapsed"
      :aria-label="$t('item.floorPlanThumb')"
      :title="$t(thumbCollapsed ? 'common.expand' : 'common.collapse')"
      @pointerdown="onThumbDragStart"
      @click="toggleThumb"
    >
      <svg viewBox="0 0 16 8" class="fp-thumb-grip" aria-hidden="true">
        <circle cx="4" cy="4" r="1.2" />
        <circle cx="8" cy="4" r="1.2" />
        <circle cx="12" cy="4" r="1.2" />
      </svg>
      <span v-if="!thumbCollapsed">{{ $t('item.floorPlanThumb') }}</span>
      <svg class="fp-thumb-chevron" viewBox="0 0 16 16" aria-hidden="true">
        <path d="M4 10l4-4 4 4" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" />
      </svg>
    </button>
    <template v-if="!thumbCollapsed">
      <svg
        class="fp-thumb-map"
        :style="{ height: `${thumbFrame.mapHeight}px` }"
        :viewBox="thumbViewBox"
        preserveAspectRatio="xMidYMid meet"
        @pointerdown="onThumbMapDown"
        @pointermove="onThumbMapMove"
        @pointerup="onThumbMapEnd"
        @pointerleave="onThumbMapEnd"
        @pointercancel="onThumbMapEnd"
      >
        <polygon v-for="r in rooms" :key="'tr' + r.id" :points="pts(r.poly)" class="fp-thumb-room" />
        <rect v-for="f in furnitures" :key="'tf' + f.id" :x="f.x" :y="f.y" :width="f.w" :height="f.h" class="fp-thumb-furn" />
        <circle v-for="it in thumbHighlightItems" :key="'ti' + it.id" :cx="it.ax" :cy="it.ay" :r="pinRadius" class="fp-thumb-item" />
        <rect
          v-if="thumbViewport"
          :x="thumbViewport.x"
          :y="thumbViewport.y"
          :width="thumbViewport.w"
          :height="thumbViewport.h"
          class="fp-thumb-viewport"
        />
        <rect
          v-if="thumbPreview"
          :x="thumbPreview.x"
          :y="thumbPreview.y"
          :width="thumbPreview.w"
          :height="thumbPreview.h"
          class="fp-thumb-preview"
        />
      </svg>
    </template>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useDragResize } from '@/utils/useDragResize'
import { pts } from './floorPlanCanvasUtil'

// 缩略图(迷你地图):右上角悬浮,可折叠成横条;拖拽手柄单击切换折叠/展开,拖动移动位置。
// 平移画板经 pan 事件回传父组件(改 view.tx/ty)。
const props = defineProps({
  rooms: { type: Array, default: () => [] },
  furnitures: { type: Array, default: () => [] },
  items: { type: Array, default: () => [] },
  highlightItemIds: { type: Array, default: () => [] },
  wrapWidth: { type: Number, default: 0 },
  wrapHeight: { type: Number, default: 0 },
  viewTx: { type: Number, default: 0 },
  viewTy: { type: Number, default: 0 },
  viewK: { type: Number, default: 1 },
})
const emit = defineEmits(['pan'])

// ---- 缩略图(迷你地图):右上角悬浮,可折叠成横条、可拖动 ----
const THUMB_W = 168
const THUMB_H = 112
const thumbCollapsed = ref(false)
const { pos: thumbPos, onDragStart, dragging } = useDragResize({ w: 80, h: 24 })
const thumbMoved = ref(false)

const thumbBounds = computed(() => {
  let minX = Infinity
  let minY = Infinity
  let maxX = -Infinity
  let maxY = -Infinity
  props.rooms.forEach((r) =>
    r.poly.forEach((p) => {
      if (p.x < minX) minX = p.x
      if (p.x > maxX) maxX = p.x
      if (p.y < minY) minY = p.y
      if (p.y > maxY) maxY = p.y
    }),
  )
  props.furnitures.forEach((f) => {
    if (f.x < minX) minX = f.x
    if (f.x + f.w > maxX) maxX = f.x + f.w
    if (f.y < minY) minY = f.y
    if (f.y + f.h > maxY) maxY = f.y + f.h
  })
  thumbHighlightItems.value.forEach((it) => {
    if (it.ax < minX) minX = it.ax
    if (it.ax > maxX) maxX = it.ax
    if (it.ay < minY) minY = it.ay
    if (it.ay > maxY) maxY = it.ay
  })
  if (!isFinite(minX)) return null
  return { minX, minY, w: Math.max(1, maxX - minX), h: Math.max(1, maxY - minY) }
})
// 外墙和边缘命中点留出一圈空白，单房间也能看清轮廓。
const thumbDimensions = computed(() => {
  const b = thumbBounds.value
  if (!b) return [0, 0, 1, 1]
  const pad = Math.max(b.w, b.h) * 0.075
  return [b.minX - pad, b.minY - pad, b.w + pad * 2, b.h + pad * 2]
})
const thumbViewBox = computed(() => thumbDimensions.value.join(' '))
// 缩略图中高亮物品(搜索结果)的绝对坐标
const thumbHighlightItems = computed(() => {
  const hit = new Set(props.highlightItemIds.map(String))
  return props.items.filter((it) => hit.has(String(it.id)) && Number.isFinite(it.ax) && Number.isFinite(it.ay))
})
// 当前可视区域(世界坐标),在缩略图上以红框标示
const thumbViewport = computed(() => {
  const w = props.wrapWidth
  const h = props.wrapHeight
  if (!w || !h) return null
  const k = props.viewK || 1
  return { x: -props.viewTx / k, y: -props.viewTy / k, w: w / k, h: h / k }
})
// useDragResize 负责拖动阈值与指针释放，实际显示位置始终限制在当前画布内。
const thumbFrame = computed(() => {
  const w = props.wrapWidth || THUMB_W + 24
  const h = props.wrapHeight || THUMB_H + 128
  // 横屏高度不足时把聊天入口的预留区移到右边，避免缩略图只剩几像素高。
  const grip = w <= 768 || h < 320 ? 44 : 24
  const wideShort = h < 272 && w >= 380
  const bottom = wideShort ? 12 : 64
  const right = wideShort ? 64 : 0
  // 沿用图纸的 3:2 比例。矮屏按剩余高度缩窄，窄屏让出左侧操作和房间名称。
  const availableHeight = Math.max(1, h - grip - bottom - 14)
  const reservedWidth = 3 * 44 + 24 + 10 // 与原生端一致，预留三个触控位和内外间距
  const preferred = Math.min(THUMB_W, Math.max(104, Math.round(w * 0.34)))
  const mapWidth = Math.min(preferred, Math.max(80, w - reservedWidth), Math.max(80, (availableHeight * THUMB_W) / THUMB_H))
  const width = Math.min(thumbCollapsed.value ? 80 : mapWidth, Math.max(1, w - right - 24))
  const mapHeight = thumbCollapsed.value ? 0 : Math.min(availableHeight, (width * THUMB_H) / THUMB_W)
  const height = mapHeight + grip + 2
  const left = thumbMoved.value ? thumbPos.value.x : w - width - right - 12
  const top = thumbMoved.value ? thumbPos.value.y : 12
  // 竖屏将小地图放在图层工具栏下方。横屏高度不足时向右避让，手柄收起后也可重新点开。
  const maxY = Math.max(0, h - height - bottom)
  const maxX = Math.max(0, w - width - right)
  const corner = 72
  const beside = w <= 760 ? 248 : 292
  const x = Math.min(maxX, Math.max(maxY < corner ? beside : 68, left))
  const y = Math.min(maxY, Math.max(x < beside ? corner : 0, top))
  return { x, y, width, grip, mapHeight }
})
// 按世界坐标反算约 3.5 像素的半径，大户型中也能辨认寻物点。
const pinRadius = computed(() => {
  const { width, mapHeight } = thumbFrame.value
  const [, , w, h] = thumbDimensions.value
  return 3.5 * Math.max(w / Math.max(1, width - 2), h / Math.max(1, mapHeight))
})
watch(
  () => props.wrapWidth > props.wrapHeight,
  () => {
    // 屏幕旋转后原来贴边的位置可能恰好盖在房间中央。
    thumbMoved.value = false
  },
)
const thumbStyle = computed(() => {
  const { x, y, width } = thumbFrame.value
  return { left: `${x}px`, top: `${y}px`, width: `${width}px` }
})

let dragged = false
const onThumbDragStart = (event) => {
  if (onDragStart(event, thumbFrame.value)) dragged = false
}
watch(
  dragging,
  (active) => {
    if (active) {
      dragged = true
      thumbMoved.value = true
    }
  },
  { flush: 'sync' },
)
const toggleThumb = (event) => {
  if (dragged && event.detail > 0) return
  thumbCollapsed.value = !thumbCollapsed.value
  onThumbMapEnd()
}

// 缩略图内部:pointerdown/pointermove 实时预览红框+平移画板;pointerup 确认
const thumbPreview = ref(null)
let activePointer = null
const onThumbMapDown = (e) => {
  if (e.button !== 0 || !e.isPrimary || activePointer !== null) return
  activePointer = e.pointerId
  onThumbMapMove(e)
}
const onThumbMapMove = (e) => {
  if (activePointer !== e.pointerId) return
  const bounds = thumbBounds.value
  const transform = e.currentTarget.getScreenCTM()
  if (!transform || !bounds) return
  // SVG 采用 xMidYMid meet。对长条户型也按真实绘制范围反算，留白点就近落在边缘。
  const point = new DOMPoint(e.clientX, e.clientY).matrixTransform(transform.inverse())
  if (!Number.isFinite(point.x) || !Number.isFinite(point.y)) return
  const x = Math.max(bounds.minX, Math.min(bounds.minX + bounds.w, point.x))
  const y = Math.max(bounds.minY, Math.min(bounds.minY + bounds.h, point.y))
  const cw = props.wrapWidth
  const ch = props.wrapHeight
  const k = props.viewK || 1
  thumbPreview.value = { x: x - cw / k / 2, y: y - ch / k / 2, w: cw / k, h: ch / k }
  emit('pan', { tx: cw / 2 - x * k, ty: ch / 2 - y * k })
}
const onThumbMapEnd = (e) => {
  if (e && e.pointerId !== activePointer) return
  activePointer = null
  thumbPreview.value = null
}
</script>

<style scoped>
/* 缩略图(迷你地图):右上角悬浮,可折叠成横条 */
.fp-thumb {
  position: absolute;
  z-index: var(--z-content);
  box-sizing: border-box;
  background: rgba(var(--color-card-rgb), 0.96);
  border: 1px solid rgba(var(--color-brand-rgb), 0.35);
  border-radius: 10px;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.12);
  user-select: none;
  touch-action: none;
}
.fp-thumb-drag {
  display: flex;
  width: 100%;
  border: 0;
  padding: 0;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font: inherit;
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--color-text-secondary);
  cursor: grab;
  border-radius: 10px 10px 0 0;
  background: rgba(184, 140, 110, 0.12);
}
.fp-thumb-drag span {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.fp-thumb-drag svg {
  flex-shrink: 0;
  pointer-events: none;
}
.fp-thumb.is-collapsed .fp-thumb-chevron {
  transform: rotate(180deg);
}
.fp-thumb.is-collapsed .fp-thumb-drag {
  border-radius: 10px;
  cursor: pointer;
  background: rgba(184, 140, 110, 0.18);
}
.fp-thumb-drag:active {
  cursor: grabbing;
}
.fp-thumb-grip {
  width: 16px;
  height: 8px;
  fill: var(--color-text-secondary);
}
.fp-thumb-map {
  width: 100%;
  display: block;
  border-radius: 0 0 10px 10px;
  cursor: pointer;
}
.fp-thumb-map > * {
  vector-effect: non-scaling-stroke;
  stroke-linejoin: round;
}
.fp-thumb-room {
  fill: rgba(var(--color-brand-rgb), 0.12);
  stroke: var(--color-text-secondary);
  stroke-width: 1.3;
}
.fp-thumb-furn {
  fill: rgba(176, 74, 58, 0.2);
  stroke: var(--color-text-secondary);
  stroke-width: 0.8;
}
.fp-thumb-item {
  fill: #e0a030;
  stroke: #fff;
  stroke-width: 1;
}
.fp-thumb-viewport {
  fill: rgba(var(--color-brand-rgb), 0.08);
  stroke: var(--color-brand);
  stroke-width: 2;
}
.fp-thumb-preview {
  fill: rgba(var(--color-brand-rgb), 0.12);
  stroke: var(--color-brand);
  stroke-width: 1.5;
  stroke-dasharray: 4 3;
}
.fp-thumb-chevron {
  width: 14px;
  height: 14px;
}
</style>
