<template>
  <div ref="board" class="chain-board">
    <h3 v-for="name in ['up', 'item', 'down']" :key="name" class="chain-title" :class="name">
      {{ $t('games.homestead.chain.' + name) }}
    </h3>
    <div class="chain-hub">
      <div ref="focus" class="chain-focus"><slot /></div>
    </div>
    <section v-for="side in ['up', 'down']" :key="side" class="chain-lane" :class="side" :aria-label="$t('games.homestead.chain.' + side)">
      <article v-for="group in groups[side]" :key="group.kind" class="chain-group">
        <svg class="chain-link" aria-hidden="true">
          <path />
          <circle r="3" />
          <polygon />
        </svg>
        <slot name="group" :group="group" :side="side" :limit="limit" />
      </article>
      <p v-if="!groups[side].length" class="hs-empty">{{ $t('games.homestead.chain.' + (side === 'up' ? 'noneUp' : 'noneDown')) }}</p>
    </section>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({ groups: { type: Object, required: true } })
const board = ref(null)
const focus = ref(null)
const limit = ref(1)
let observer
let scroller
let branches = []
let lastTop

// 曲线在同一坐标系里从来源指向物品、从物品指向用途。展开分组和字体换行都会改变锚点。
function draw() {
  const box = board.value.getBoundingClientRect()
  const hub = focus.value.getBoundingClientRect()
  lastTop = hub.top - box.top
  const gap = Math.min(14, (hub.height * 0.6) / Math.max(1, props.groups.up.length, props.groups.down.length))
  const width = Math.min(8, box.width / 60)
  const compact = box.width <= 620
  const anchors = branches.map(({ el }) => el.getBoundingClientRect())
  branches.forEach(({ path, dot, arrow, side, index }, i) => {
    const rect = anchors[i]
    const offset = compact ? 0 : (index - (props.groups[side].length - 1) / 2) * gap
    const y = lastTop + hub.height / 2 + offset
    const mid = rect.top - box.top + rect.height / 2
    const up = side === 'up'
    const x1 = (up ? rect.right : hub.right) - box.left
    const x2 = (up ? hub.left : rect.left) - box.left - 1
    const y1 = up ? mid : y
    const y2 = up ? y : mid
    const bend = (x2 - x1) * 0.55
    // 窄屏共用一根竖线，避免多条陡峭的曲线挤在一起。
    const route = compact ? `H${x1 + (x2 - x1) * 0.4} V${y2} H${x2 - width}` : `C${x1 + bend} ${y1} ${x2 - bend} ${y2} ${x2 - width} ${y2}`
    path.setAttribute('d', `M${x1} ${y1} ${route}`)
    dot.setAttribute('cx', x1)
    dot.setAttribute('cy', y1)
    arrow.setAttribute('points', `${x2},${y2} ${x2 - width},${y2 - width * 0.65} ${x2 - width},${y2 + width * 0.65}`)
  })
}

// 吸顶前各节点同时滚动，不用重绘。只改 SVG 几何属性，滚动不触发组件重渲染。
function onScroll() {
  if (focus.value.getBoundingClientRect().top - board.value.getBoundingClientRect().top !== lastTop) draw()
}
function observe() {
  observer.disconnect()
  branches = ['up', 'down'].flatMap((side) =>
    Array.from(board.value.querySelectorAll('.' + side + ' > .chain-group'), (el, index) => {
      const svg = el.querySelector('.chain-link')
      return { el, side, index, path: svg.querySelector('path'), dot: svg.querySelector('circle'), arrow: svg.querySelector('polygon') }
    }),
  )
  observer.observe(board.value)
  observer.observe(focus.value)
  for (const { el } of branches) observer.observe(el)
}
onMounted(() => {
  observer = new ResizeObserver(() => {
    const lane = board.value.querySelector('.chain-lane')
    limit.value = Math.max(1, Math.floor((lane.clientWidth - 12) / 62))
    draw()
  })
  scroller = board.value.closest('.hs-main')
  scroller?.addEventListener('scroll', onScroll, { passive: true })
  observe()
})
watch(() => props.groups, observe, { flush: 'post' })
onBeforeUnmount(() => {
  observer.disconnect()
  scroller?.removeEventListener('scroll', onScroll)
})
</script>

<style scoped>
.chain-board {
  display: grid;
  position: relative;
  grid-template-columns: minmax(0, 1fr) clamp(96px, 19%, 194px) minmax(0, 1fr);
  column-gap: clamp(20px, 6%, 96px);
  row-gap: 12px;
  isolation: isolate;
}
.up {
  --flow: var(--color-brand);
}
.down {
  --flow: var(--hs-rare-ink);
}
.chain-title {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin: 0;
  color: var(--flow, var(--color-text));
  font-size: 15px;
  font-weight: 800;
}
.chain-title::before,
.chain-title::after {
  content: '';
  flex: 1;
  height: 1px;
  background: color-mix(in srgb, currentColor 24%, transparent);
}
.chain-lane,
.chain-hub {
  display: flex;
  flex-direction: column;
  grid-row: 2;
  min-width: 0;
  gap: 8px;
}
.chain-lane.up {
  grid-column: 1;
}
.chain-hub {
  grid-column: 2;
}
.chain-lane.down {
  grid-column: 3;
}
.chain-lane::before,
.chain-lane::after,
.chain-hub::before,
.chain-hub::after {
  content: '';
  flex: 1;
  margin-block: -4px;
}
.chain-lane::before,
.chain-hub::before {
  max-height: min(16vh, 136px);
}
.chain-focus {
  position: sticky;
  top: 10px;
}
.chain-group {
  border: 1px solid var(--hs-line);
  border-radius: 12px;
  background: var(--color-card);
  box-shadow: var(--hs-inset);
  min-width: 0;
}
.chain-group:is(:hover, :focus-within) {
  border-color: var(--flow);
}
.chain-link {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  color: var(--flow);
  fill: currentColor;
  opacity: 0.7;
  pointer-events: none;
}
.chain-link path {
  stroke: currentColor;
  stroke-width: 1.8;
  stroke-linejoin: round;
  fill: none;
}
.chain-group:is(:hover, :focus-within) .chain-link {
  opacity: 1;
}
.chain-group:is(:hover, :focus-within) .chain-link path {
  stroke-width: 3;
}
.chain-lane .hs-empty {
  font-size: 12px;
  text-align: center;
}
@container (max-width: 620px) {
  .chain-board {
    column-gap: 5.5%;
    row-gap: 6px;
  }
  .chain-title {
    gap: 3px;
    font-size: 12px;
  }
  .chain-group {
    border-radius: 8px;
  }
  .chain-lane::before,
  .chain-hub::before {
    max-height: 60px;
  }
}
</style>
