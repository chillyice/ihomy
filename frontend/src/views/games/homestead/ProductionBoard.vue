<template>
  <div class="production-board">
    <div class="board-controls">
      <button v-if="selected" type="button" class="hs-mini" @click="$emit('clear')">← {{ label('reset') }}</button>
      <select v-if="categories.length > 1" v-model="category" :aria-label="label('uses')">
        <option value="">{{ label('uses') }}</option>
        <option v-for="key in categories" :key="key" :value="key">{{ categoryName(key) }}</option>
      </select>
      <select v-if="types.length" v-model="type" :aria-label="$t('games.homestead.arsenal.filter')">
        <option value="">{{ $t('games.homestead.arsenal.all') }}</option>
        <option v-for="key in types" :key="key" :value="key">
          {{ $t('games.homestead.' + (key === 'armor' ? 'arsenal.' : 'attackTypes.') + key) }}
        </option>
      </select>
      <label><input v-model="unlocked" type="checkbox" />{{ $t('games.homestead.workCard.unlocked') }}</label>
      <button v-if="research" class="hs-mini" type="button" :aria-expanded="studying" @click="$emit('study')">
        {{ label('study') }} {{ studying ? '▴' : '▾' }}
      </button>
    </div>
    <div class="focus-viewport">
      <div v-if="selected" class="legend">
        <span>{{ label('before') }}</span
        ><b>{{ label('picked') }}</b
        ><span>{{ label('after') }}</span>
      </div>
      <div ref="focusArea" :style="{ '--lanes': stagesShown.length }" class="flow" :class="{ 'has-pick': selected }">
        <div v-for="index in stagesShown" :key="index" class="lane">
          <h3>
            {{ label(stages[index]) }} <small>{{ selected ? focused[index].length : columns[index].length }}</small>
          </h3>
          <template v-if="selected">
            <button
              v-for="node in focused[index]"
              :key="node.id"
              type="button"
              class="recipe"
              :class="{ picked: node.id === selected }"
              :data-node="node.id"
              :style="tone(node)"
              :title="[node.title, node.hint].filter(Boolean).join(' · ')"
              :data-state="node.state"
              :aria-pressed="node.id === selected"
              @click="pick(node)"
            >
              <ReferenceIcon :code="node.art" :size="40" />
              <span
                >{{ node.name }}<small>{{ meta(node) }}</small
                ><small class="status">{{ status(node) }}</small></span
              >
            </button>
          </template>
        </div>
        <svg v-if="selected" aria-hidden="true">
          <g v-for="(link, i) in paths" :key="i" :class="{ output: link.output }">
            <path :d="link.d" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" />
            <path :d="link.tip" fill="currentColor" />
          </g>
        </svg>
      </div>
    </div>
    <div class="catalog" :style="{ '--lanes': stagesShown.length }" :class="{ dimmed: selected }">
      <div v-for="index in stagesShown" :key="index" class="lane">
        <button
          v-for="node in columns[index].filter((n) => !focus.related.has(n.id))"
          :key="node.id"
          type="button"
          class="recipe"
          :class="{ locked: node.muted }"
          :data-recipe="node.id"
          :style="tone(node)"
          :title="[node.title, node.hint].filter(Boolean).join(' · ')"
          :data-state="node.state"
          @click="pick(node)"
        >
          <ReferenceIcon :code="node.art" :size="34" />
          <span
            >{{ node.name }}<small>{{ meta(node) }}</small
            ><small class="status">{{ status(node) }}</small></span
          >
        </button>
      </div>
    </div>
    <p v-if="!columns.some((c) => c.length)" class="hs-empty">{{ $t('games.homestead.workCard.noUnlocked') }}</p>
  </div>
</template>

<script setup>
import { computed, ref, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ReferenceIcon from './ReferenceIcon.vue'
import { tierLabel } from '@/utils/games/homesteadTier'
import { productionFocus, productionGraph, productionNodes } from './productionFlow'
const props = defineProps({
  actions: Array,
  tools: Array,
  gear: Array,
  itemName: Function,
  selected: String,
  research: Boolean,
  studying: Boolean,
})
const emit = defineEmits(['pick', 'clear', 'study'])
const { t, locale } = useI18n()
const { t: label } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      before: '上游材料',
      picked: '当前选择',
      after: '下游用途',
      first: '初步加工',
      second: '二次加工',
      product: '成品',
      equipment: '装备',
      reset: '查看全部',
      uses: '全部用途',
      study: '工艺研习',
      READY: '可做',
      MATERIALS: '无材料',
      LOCKED: '需{n}级',
      MAX: '已满阶',
    },
    en: {
      before: 'Materials',
      picked: 'Selected',
      after: 'Uses',
      first: 'Primary',
      second: 'Secondary',
      product: 'Products',
      equipment: 'Gear',
      reset: 'Show all',
      uses: 'All uses',
      study: 'Research',
      READY: 'Ready',
      MATERIALS: 'Missing materials',
      LOCKED: 'Requires Lv.{n}',
      MAX: 'Max tier',
    },
  },
})
const stages = ['first', 'second', 'product', 'equipment']
const category = ref(''),
  type = ref(''),
  unlocked = ref(false)
const nodes = computed(() => productionNodes(props.actions, props.tools, props.gear, props.itemName))
const categories = computed(() => [...new Set(nodes.value.map((n) => n.category || n.purpose).filter(Boolean))])
const types = computed(() => [...new Set(nodes.value.map((n) => n.type).filter(Boolean))])
function categoryName(key) {
  if (['life', 'battle', 'both'].includes(key)) return t('games.homestead.workshopLabels.' + key)
  if (key === 'PRODUCT') return label('product')
  if (key === 'tool') return t('games.homestead.category.TOOL')
  if (['FIRST', 'SECOND', 'ZONE'].includes(key)) return t('games.homestead.workshop.stage.' + key)
  const kind = key.replace(/^BOOSTER_/, '')
  if (['SUPPLY', 'REPAIR', 'FOOD', 'DRINK', 'OTHER'].includes(kind))
    return t('games.homestead.category.' + (kind === 'OTHER' ? 'BOOSTER' : kind))
  const name = t('games.homestead.buffKind.' + kind)
  return key.startsWith('BOOSTER_') ? t('games.homestead.workCard.booster', { name }) : name
}
const focus = computed(() => productionFocus(productionGraph(nodes.value), props.selected))
const columns = computed(() =>
  stages.map((_, i) =>
    nodes.value.filter(
      (n) =>
        n.stage === i &&
        (focus.value.related.has(n.id) ||
          ((!unlocked.value || !n.muted) &&
            (!category.value || category.value === (n.category || n.purpose)) &&
            (!type.value || i !== 3 || type.value === n.type))),
    ),
  ),
)
// 纯成品手艺不预留三列空白，装备制造保留四道工序。
const stagesShown = computed(() =>
  nodes.value.some((n) => n.stage === 3) ? [0, 1, 2, 3] : [0, 1, 2].filter((i) => nodes.value.some((n) => n.stage === i)),
)
const focused = computed(() => columns.value.map((rows) => rows.filter((n) => focus.value.related.has(n.id))))
const tone = (n) => ({ '--rim': n.tier >= 1 && n.tier <= 9 ? `var(--tier-${n.tier})` : 'var(--hs-line-soft)' })
function status(n) {
  return ['READY', 'MATERIALS', 'LOCKED', 'MAX'].includes(n.state) ? label(n.state, { n: n.level }) : n.hint
}
const meta = (n) =>
  [tierLabel(n.tier, locale.value), n.level && n.state !== 'LOCKED' ? t('games.homestead.workCard.level', { n: n.level }) : '']
    .filter(Boolean)
    .join(' · ')
function pick(n) {
  if (n.id !== props.selected) emit('pick', n)
}
const focusArea = ref(null)
const paths = ref([])
let resize
function draw() {
  const area = focusArea.value
  if (!area || !props.selected) {
    paths.value = []
    return
  }
  const box = area.getBoundingClientRect()
  const positions = new Map([...area.querySelectorAll('[data-node]')].map((e) => [e.dataset.node, e.getBoundingClientRect()]))
  const lines = []
  const outgoing = new Set([props.selected])
  for (const id of outgoing) for (const edge of focus.value.edges) if (edge.from === id) outgoing.add(edge.to)
  const rects = [...positions.values()]
  const detour = Math.min(...rects.map((r) => r.top)) - box.top - 9
  for (const edge of focus.value.edges) {
    const a = positions.get(edge.from),
      b = positions.get(edge.to)
    if (!a || !b) continue
    const x = a.right - box.left,
      y = a.top + a.height / 2 - box.top,
      u = b.left - box.left - 1,
      v = b.top + b.height / 2 - box.top
    const gap = (u - x) / 2
    // 跳过有卡片的中间列时绕走标题下的留白，同列配方走外侧。
    let d
    if (a.left === b.left) d = `M${b.left - box.left} ${y} H${u - 7} V${v} H${u}`
    else if (u < x || (gap > a.width / 2 && rects.some((r) => r.left > a.left && r.left < b.left)))
      d = `M${x} ${y} h7 V${detour} H${u - 8} V${v} H${u}`
    else d = `M${x} ${y} h${gap} V${v} H${u}`
    lines.push({ d, tip: `M${u} ${v} l-5 -3 v6 Z`, output: outgoing.has(edge.from) })
  }
  paths.value = lines
}
onMounted(() => {
  resize = new ResizeObserver(draw)
  resize.observe(focusArea.value)
})
onUnmounted(() => resize?.disconnect())
watch(
  () => props.selected,
  async (id) => {
    await nextTick()
    draw()
    if (focusArea.value) {
      const board = focusArea.value.closest('.hs-production')
      focusArea.value.parentElement.scrollTop = 0
      const order = board?.querySelector('.hs-order')
      if (order) order.scrollTop = 0
      if (id) board?.scrollIntoView({ block: 'start' })
    }
  },
  { immediate: true },
)
watch(() => focus.value.edges.map((e) => e.from + '>' + e.to).join('|'), draw, { flush: 'post' })
</script>

<style scoped>
.production-board {
  min-width: 0;
  container-type: inline-size;
}
.legend {
  display: flex;
  align-items: center;
  gap: 14px;
  color: var(--hs-gold);
  padding: 0 8px 8px;
  font-size: 12px;
}
.legend span:first-child {
  color: var(--color-brand);
}
.legend span:last-child {
  color: var(--hs-brass);
}
.legend span:before {
  content: '→';
  padding-right: 4px;
}
.legend b:before {
  content: '◆';
  padding-right: 4px;
}
.board-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  margin-bottom: 12px;
  padding: 0 6px 10px;
  border-bottom: 1px solid var(--hs-edge);
  font-size: 14px;
}
.board-controls button[aria-expanded] {
  margin-inline-start: auto;
}
.board-controls select {
  max-width: 100%;
  padding: 6px;
  color: var(--color-text);
  border: 1px solid var(--hs-line);
  background: var(--color-card);
  border-radius: 6px;
}
.board-controls label {
  display: flex;
  align-items: center;
  gap: 5px;
}
.flow,
.catalog {
  --lanes: 4;
  position: relative;
  display: grid;
  grid-template-columns: repeat(var(--lanes), minmax(0, 1fr));
  gap: clamp(16px, 3cqw, 26px);
  padding-inline: 8px;
  align-items: start;
}
.flow {
  scroll-margin-block-start: 52px;
  margin-bottom: 8px;
}
.flow.has-pick {
  padding-bottom: 14px;
  border-bottom: 1px solid var(--hs-line-soft);
}
.lane {
  display: grid;
  gap: 7px;
  min-width: 0;
}
.lane h3 {
  margin: 0;
  text-align: center;
  font-size: 14px;
  padding: 7px 0;
  color: var(--color-brand);
  border: 1px solid var(--hs-edge);
  border-radius: var(--hs-item-radius);
  background: linear-gradient(90deg, transparent, var(--hs-wash) 25% 75%, transparent);
  letter-spacing: 0.08em;
  overflow-wrap: anywhere;
}
.lane h3 small {
  font-weight: 400;
  color: var(--color-text-secondary);
}
.has-pick h3 {
  margin-bottom: 13px;
}
.recipe {
  display: flex;
  align-items: center;
  padding: 9px;
  gap: 10px;
  min-height: 60px;
  border: 1px solid var(--color-border);
  border-radius: var(--hs-item-radius);
  box-shadow: var(--hs-item-inset);
  text-align: left;
  background: var(--hs-item-face);
  color: var(--color-text);
  cursor: pointer;
  font: inherit;
  font-weight: 650;
  font-size: 15px;
  line-height: 1.45;
  overflow-wrap: anywhere;
  min-width: 0;
}
.recipe small {
  display: block;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 400;
}
.recipe small:not(.status) {
  color: color-mix(in srgb, var(--rim) 48%, var(--color-text));
}
.recipe[data-state='READY'] .status {
  color: var(--color-brand);
  font-weight: 700;
}
.recipe[data-state='MATERIALS'] .status {
  color: var(--color-danger);
}
.recipe[data-state='LOCKED'] {
  background: var(--color-bg-2);
  border-color: var(--hs-line-soft);
}
.recipe.locked {
  color: var(--color-text-secondary);
}
.recipe.locked :deep(.reference-icon) {
  filter: saturate(0.6);
}
.dimmed .recipe:not(:hover, :focus-visible) {
  opacity: 0.74;
}
.recipe.picked,
.recipe:hover,
.recipe:focus-visible {
  outline: 2px solid var(--hs-gold);
  outline-offset: 1px;
}
.recipe.picked {
  background: var(--hs-jade);
  color: var(--hs-on-jade);
}
.recipe.picked small:not(.status),
.recipe.picked .status {
  color: inherit;
}
.recipe.picked :deep(.reference-icon) {
  background: #fff5dbd9;
  border-radius: var(--hs-radius);
}
.recipe:not(.picked) .status::before {
  content: '';
  display: inline-block;
  vertical-align: middle;
  margin-inline-end: 5px;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}
.flow svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
  color: var(--color-brand);
}
.output {
  color: var(--hs-brass);
}
.catalog .lane:only-child {
  grid-template-columns: repeat(auto-fill, minmax(min(150px, 100%), 1fr));
}
.flow .lane:only-child .recipe {
  justify-content: center;
}
.catalog .lane {
  align-content: start;
  max-height: 68dvh;
  overflow: auto;
  scrollbar-width: thin;
  padding: 3px;
  margin: -3px;
}

@container (max-width:670px) {
  .recipe {
    flex-direction: column;
    text-align: center;
    gap: 2px;
    padding: 5px 1px;
    font-size: 12px;
  }
  .lane h3 {
    font-size: 12px;
    line-height: 18px;
    padding: 4px 0;
  }
  .lane h3 small {
    display: block;
  }
}
@media (max-width: 1000px) {
  .production-board {
    display: contents;
  }
  .catalog {
    order: 3;
  }
  .flow,
  .catalog {
    padding-inline: 6px;
    gap: 15px;
  }
  .focus-viewport:has(.has-pick) {
    max-height: 40dvh;
    overflow: auto;
    scrollbar-width: thin;
  }
  .recipe {
    flex-direction: column;
    text-align: center;
    gap: 2px;
    padding: 5px 1px;
    font-size: 12px;
  }
  .lane h3 {
    font-size: 12px;
    line-height: 18px;
    padding: 4px 0;
  }
  .lane h3 small {
    display: block;
  }
}
@media (max-width: 500px) {
  .flow,
  .catalog {
    gap: 9px;
    padding-inline: 3px;
  }
  .recipe {
    padding-top: 8px;
  }
  .recipe:not(.picked) .status::before {
    display: none;
  }
  .board-controls button[aria-expanded] {
    margin-inline-start: 0;
  }
}
</style>
