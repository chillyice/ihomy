<template>
  <section class="atlas">
    <div class="atlas-nav">
      <nav :aria-label="label('journey')">
        <button
          v-if="academy"
          type="button"
          class="hs-filter-chip"
          :class="{ 'is-on': selected?.code === academy.code }"
          :aria-pressed="selected?.code === academy.code"
          @click="pick(academy.code, true)"
        >
          <ReferenceIcon code="ACADEMY" :size="22" /> {{ academy.name }}
        </button>
        <button
          v-for="(district, i) in districts"
          :key="district.key"
          type="button"
          class="hs-filter-chip"
          :class="{ 'is-on': i === chapter }"
          :aria-pressed="i === chapter"
          @click="visit(i)"
        >
          {{ label(district.key) }}
        </button>
      </nav>
      <label
        >{{ label('find') }}
        <select :value="selected?.code" @change="pick($event.target.value, true)">
          <optgroup v-for="group in groups" :key="group.key" :label="$t(group.title)">
            <option v-for="row in group.rows" :key="row.code" :value="row.code">{{ row.name }} · {{ row.level }}/{{ row.maxLevel }}</option>
          </optgroup>
        </select></label
      >
    </div>
    <div class="mount">
      <div
        ref="viewport"
        class="pan"
        tabindex="0"
        role="region"
        :aria-label="label('drag')"
        @scroll.passive="updateChapter"
        @pointerdown="startDrag"
        @pointermove="move"
        @pointerup="endDrag"
        @pointercancel="endDrag"
        @lostpointercapture="endDrag"
        @pointerleave="leave"
        @click.capture="cancelDragClick"
      >
        <div ref="sheet" class="scroll-sheet" :style="sheetStyle">
          <div class="backdrop" :style="{ gridTemplateColumns: tracks }" aria-hidden="true">
            <img
              v-for="district in districts"
              :key="district.key"
              class="landscape"
              :src="landscapes[district.key]"
              alt=""
              draggable="false"
              decoding="async"
            />
          </div>
          <div
            v-for="site in sites"
            :key="site.code"
            class="plot"
            :style="{ width: siteSize, left: (site.x / width) * 100 + '%', top: (site.y / height) * 100 + '%' }"
          >
            <button type="button" class="site" :aria-pressed="selected?.code === site.code" :title="site.row.name" @click="pick(site.code)">
              <YardLandmark :code="site.code" :level="site.code === selected?.code ? viewLevel : site.row.level" />
              <YardActivity
                v-if="site.row.phase && (site.code !== selected?.code || viewLevel === site.row.level)"
                :phase="site.row.phase"
              />
              <span v-if="site.code === selected?.code && viewLevel !== site.row.level" class="flag">{{
                label('see', { n: viewLevel })
              }}</span
              ><span v-else-if="site.row.phaseText" class="flag">{{ label('working') }}</span>
              <span class="plaque"
                ><b>{{ site.row.name }}</b
                ><em>{{ site.row.level }}</em></span
              >
            </button>
            <button
              v-if="site.decor"
              type="button"
              class="ornament"
              :aria-pressed="selected?.code === site.decor.code"
              :class="{ built: site.decor.level }"
              :title="site.decor.name"
              :aria-label="site.decor.name"
              @click="pick(site.decor.code)"
            >
              <YardLandmark v-if="site.decor.level" :code="site.decor.code" :level="site.decor.level" :max-level="site.decor.maxLevel" />
              <YardActivity v-else-if="site.decor.phase === 'planning' || site.decor.phase === 'constructing'" :phase="site.decor.phase" />
              <span v-else aria-hidden="true">{{ site.decor.phaseText ? '…' : '+' }}</span>
            </button>
          </div>
        </div>
      </div>
    </div>
    <div class="caption">
      <span>{{ label('built', { n: built, count: sites.length }) }}</span>
      <span>{{ label('drag') }}</span>
    </div>
    <div v-if="selected" class="ledger">
      <div class="growth">
        <div class="growth-art">
          <YardLandmark :code="selected.code" :level="viewLevel" :max-level="selected.maxLevel" />
          <YardActivity v-if="viewLevel === selected.level" :phase="selected.phase" />
        </div>
        <div>
          <div class="preview-label">
            <strong aria-live="polite">{{ label(viewLevel === selected.level ? 'now' : 'see', { n: viewLevel }) }}</strong>
            <button v-if="viewLevel !== selected.level" type="button" @click="preview = null">{{ label('back') }}</button>
          </div>
          <div class="scale" role="group" :aria-label="label('try')">
            <button
              v-for="(_, i) in selected.maxLevel + 1"
              type="button"
              :key="i"
              :aria-pressed="i === viewLevel"
              :class="{ done: i <= selected.level }"
              @click="preview = i"
            >
              {{ i }}
            </button>
          </div>
          <small>{{ label('try') }}</small>
        </div>
      </div>
      <div class="budget">
        <YardBuild
          class="illustrated"
          :row="selected"
          v-bind="{ busy, itemName, upgradeBuilding, hireWorker, investBuilding, coins }"
          @inspect="prepare"
        />
        <div class="links">
          <button v-if="partner" type="button" @click="pick(partner.code)">
            {{ label(selected.group === 'DECOR' ? 'house' : 'detail') }} · {{ partner.name }} ↗
          </button>
          <button v-if="short" type="button" :data-hs-item="short.item" @click="prepare(short.item)">
            {{ label('source', { name: itemName(short.item) }) }} ↗
          </button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { districts, height, width, locateSites } from './yardMap'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import { landscapes } from './yardLandscape'
import YardBuild from './YardBuild.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import YardActivity from './YardActivity.vue'
import YardLandmark from './YardLandmark.vue'

const props = defineProps({
  buildingRows: Array,
  groups: Array,
  busy: Boolean,
  itemName: Function,
  upgradeBuilding: Function,
  hireWorker: Function,
  investBuilding: Function,
  coins: Number,
  initialCode: String,
  inventory: Object,
})
const emit = defineEmits(['inspect', 'supply'])
function prepare(item) {
  const row = selected.value
  if (row.phaseText || (props.inventory[item] || 0) >= row.materials.find((m) => m.item === item)?.qty) return emit('inspect', item)
  emit('supply', item, supplyGoal('YARD', row.name, row.materials, row.code))
}
const { t: label } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      journey: '小院长卷',
      grove: '山林作坊',
      fields: '田畴农舍',
      quay: '水岸市集',
      forge: '炉火街',
      peaks: '练武峰',
      find: '寻址',
      working: '在建',
      built: '已建成 {n} / {count} 处',
      drag: '左右拖动长卷，点场地查看，点 ＋ 添摆件',
      now: '当前 · {n} 级',
      see: '预览 · {n} 级',
      try: '点等级看外观，建造按当前等级结算',
      back: '看当前',
      detail: '摆件',
      house: '所在场地',
      source: '找{name}',
    },
    en: {
      journey: 'Homestead scroll',
      grove: 'Woodland',
      fields: 'Farmland',
      quay: 'Wharf',
      forge: 'Forge Lane',
      peaks: 'Summit',
      find: 'Find',
      working: 'Building',
      built: '{n} / {count} built',
      drag: 'Drag to explore, select a site or use + for décor',
      now: 'Current · Lv. {n}',
      see: 'Preview · Lv. {n}',
      try: 'Preview any level. Costs follow your actual level.',
      back: 'Reset',
      detail: 'Décor',
      house: 'Site',
      source: 'Find {name}',
    },
  },
})
// 以 840 宽的窗口为基准，在收短长卷的同时保持每处建筑 163 宽。
const siteSize = (163 / width) * 100 + '%'
const sheetStyle = {
  aspectRatio: width + '/' + height,
  width: `clamp(${width * 0.9}px, ${width / 8.4}cqw, ${width * 1.17}px)`,
}
const tracks = districts.map((district) => district.width + 'fr').join(' ')
const viewport = ref(null),
  sheet = ref(null)
const academy = computed(() => props.buildingRows.find((row) => row.code === 'ACADEMY'))
const sites = computed(() => locateSites(props.buildingRows))
const built = computed(() => sites.value.filter((site) => site.row.level > 0).length)
const code = ref(props.initialCode || props.buildingRows.find((row) => row.phaseText)?.code || '')
const selected = computed(() => props.buildingRows.find((row) => row.code === code.value) || props.buildingRows[0])
const short = computed(() => !selected.value?.phaseText && selected.value?.materials?.find((m) => (props.inventory?.[m.item] || 0) < m.qty))
const location = computed(() => sites.value.find((site) => site.code === selected.value?.code || site.decor?.code === selected.value?.code))
const partner = computed(() => (selected.value?.group === 'DECOR' ? location.value?.row : location.value?.decor))
const preview = ref(null)
const viewLevel = computed(() => preview.value ?? selected.value?.level)
watch([() => selected.value?.level, () => Boolean(selected.value?.phaseText)], () => {
  preview.value = null
})
const chapter = ref(0)
function updateChapter() {
  const el = viewport.value
  const x = ((el.scrollLeft + el.clientWidth / 2) / sheet.value.clientWidth) * width
  chapter.value = districts.findLastIndex((district) => x >= district.left)
}
function center(x, instant) {
  const el = viewport.value
  el.scrollTo({
    left: (x / width) * sheet.value.clientWidth - el.clientWidth / 2,
    behavior: instant || window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth',
  })
}
function pick(key, scroll = false) {
  code.value = key
  preview.value = null
  if (scroll && location.value) center(location.value.x)
}
function visit(i) {
  const first = sites.value.find((site) => site.district === i)
  if (first) pick(first.code)
  const district = districts[i]
  const visible = (viewport.value.clientWidth / sheet.value.clientWidth) * width
  center(visible < district.width && first ? first.x : district.left + district.width / 2)
}
onMounted(() => {
  if (location.value) center(location.value.x, true)
})
// 触屏原生惯性滚动，鼠标拖出阈值才捕获指针，避免误选经过的房屋。
let drag = null,
  moved = false
function startDrag(e) {
  moved = false
  if (e.pointerType === 'mouse' && e.button === 0) drag = { id: e.pointerId, x: e.clientX, left: viewport.value.scrollLeft }
}
function move(e) {
  if (!e.buttons) return endDrag()
  if (e.pointerId !== drag?.id) return
  const dx = e.clientX - drag.x
  if (!moved) {
    if (Math.abs(dx) < 5) return
    moved = true
    viewport.value.setPointerCapture(drag.id)
  }
  viewport.value.scrollLeft = drag.left - dx
}
function leave() {
  if (!moved) endDrag()
}
function endDrag() {
  drag = null
}
function cancelDragClick(e) {
  if (moved && e.detail) e.stopPropagation()
  moved = false
}
</script>

<style scoped>
.atlas {
  container-type: inline-size;
  flex: none;
  color: var(--color-text);
  min-width: 0;
}
.atlas :where(button:not(.hs-filter-chip)) {
  font: inherit;
  color: inherit;
  cursor: pointer;
  background: none;
  padding: 0;
  border: 0;
}
.atlas button:focus-visible {
  outline: 3px solid var(--gs-accent);
  outline-offset: 2px;
}
.atlas-nav,
nav,
.caption,
.links,
.preview-label,
.scale {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.atlas-nav,
.caption,
.preview-label {
  justify-content: space-between;
}
.atlas-nav {
  gap: 12px;
  margin-bottom: 14px;
}
nav {
  gap: 10px;
}
.atlas-nav .hs-filter-chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: auto;
  min-height: 34px;
  padding: 5px 14px;
  line-height: 1.4;
}
.atlas-nav label {
  display: flex;
  align-items: center;
  gap: 8px;
}
.atlas-nav label,
.caption,
.growth small {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.atlas select {
  border: 1px solid var(--color-border);
  border-radius: 4px;
  background: var(--color-card);
  padding: 5px 8px;
  color: var(--color-text);
  font: inherit;
  max-width: 70cqw;
}
.mount {
  position: relative;
  isolation: isolate;
  border-block: 2px solid #9a7640;
  box-shadow: 0 2px 6px #391f081d;
}
.mount::before,
.mount::after {
  position: absolute;
  content: '';
  inset: -5px auto -5px 0;
  width: 10px;
  z-index: var(--z-content);
  pointer-events: none;
  background: linear-gradient(90deg, #4a301b, #996135 21%, #d19f68 38%, #794622 66%, #533019);
  box-shadow: 2px 0 7px #3a230b4d;
  border-radius: 3px;
}
.mount::after {
  right: 0;
  left: auto;
  transform: scaleX(-1);
}
.pan {
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: thin;
  scrollbar-color: #b3935f #e9d7b1;
  overscroll-behavior-x: contain;
  cursor: grab;
  user-select: none;
  background: #e9dfbc;
}
.pan:active {
  cursor: grabbing;
}
.scroll-sheet {
  position: relative;
  container-type: inline-size;
  line-height: 1;
}
.backdrop {
  position: absolute;
  inset: 0;
  display: grid;
  grid-template-rows: 100%;
  overflow: hidden;
  pointer-events: none;
}
/* 画稿比每段宽 8%，两侧各借 4% 接住相邻的山脊、村路和水线。 */
.landscape {
  object-fit: cover;
  width: 108%;
  max-width: none;
  height: 100%;
  margin-left: -4%;
}
.landscape + .landscape {
  mask-image: linear-gradient(92deg, transparent 2.5%, #000 6.5%);
}
.plot {
  position: absolute;
  transform: translate(-50%, -79%);
}
.plot .yard-landmark {
  display: block;
  width: 100%;
  pointer-events: none;
}
.site {
  display: block;
  position: relative;
  width: 100%;
}
.site .yard-landmark {
  transition: transform 0.18s ease-out;
  transform-origin: center 85%;
}
.site[aria-pressed='true'] .yard-landmark,
.site:hover .yard-landmark {
  transform: translateY(-3px) scale(1.055);
  filter: drop-shadow(0 1px 3px #fff3cc);
}
.site[aria-pressed='true']::before {
  content: '';
  position: absolute;
  inset: 54% 3% 3%;
  background: #ffdf788c;
  border-radius: 50%;
  box-shadow:
    0 0 0 2px #fff5c3,
    0 0 0 4px #b9742f;
}
.plaque {
  display: flex;
  align-items: center;
  position: absolute;
  top: 82%;
  left: 50%;
  transform: translateX(-50%);
  white-space: nowrap;
  gap: 7px;
  line-height: 22px;
  border: 1px solid #694628;
  color: #38250f;
  background: #fff0c9;
  border-radius: 3px;
  padding: 1px 4px 1px 8px;
  box-shadow:
    0 2px 0 #63412699,
    0 3px 5px #34261348;
  font-size: clamp(12px, 0.31cqw, 15px);
}
.plaque em {
  font-size: 11px;
  font-style: normal;
  line-height: 17px;
  min-width: 18px;
  border-radius: 2px;
  background: #d9bd85;
  font-weight: 700;
  color: #442f0f;
}
.site[aria-pressed='true'] .plaque,
.site:hover .plaque {
  background: #154f43;
  color: #fff4d0;
  border-color: #fff1b6;
  box-shadow:
    0 0 0 2px #28493c,
    0 4px 8px #33220645;
}
.site[aria-pressed='true'] em {
  background: #ffe5ac;
}
.flag {
  position: absolute;
  top: 23%;
  left: 7%;
  font-size: 12px;
  background: #963d27;
  border: 1px solid #fcdba6;
  color: white;
  padding: 5px;
}
button.ornament {
  position: absolute;
  bottom: 15%;
  right: -5%;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  font-size: 21px;
  color: #422906;
  background: #fff2c9;
  box-shadow:
    inset 0 0 0 2px #916733,
    0 2px 5px #381b0045;
}
.growth-art {
  position: relative;
}
.site:has(+ .ornament) .yard-activity {
  right: max(12%, 30px - 5%);
}
button.ornament .yard-activity {
  width: 90%;
  top: 5%;
  right: 5%;
}
button.ornament.built {
  height: auto;
  width: 41%;
  right: -16%;
  bottom: 13%;
  background: none;
  box-shadow: none;
}
button.ornament[aria-pressed='true'],
button.ornament:hover {
  outline: 2px solid #145344;
  outline-offset: 2px;
  background: #fff2c9;
}
.caption {
  margin: 9px 0 12px;
}
.caption span:first-child {
  color: var(--gs-accent);
  font-weight: bold;
}
.ledger,
.growth {
  display: grid;
  align-items: center;
  gap: 14px;
}
.ledger {
  grid-template-columns: minmax(350px, 0.95fr) 1.12fr;
  background: rgba(var(--color-card-rgb), 0.58);
  border-block: 1px solid var(--color-border);
  padding: 12px;
}
.growth {
  grid-template-columns: minmax(100px, 0.55fr) 1fr;
  gap: 7px;
}
.growth .yard-landmark {
  width: 100%;
  background: radial-gradient(ellipse at 50% 70%, #dfb96441, transparent 71%);
}
.growth strong {
  font-size: 14px;
}
.growth button,
.links button {
  font-size: 12px;
  color: var(--gs-accent);
  min-height: 26px;
}
.scale {
  gap: 2px;
  flex-wrap: nowrap;
  margin: 5px 0;
}
.scale button {
  flex: 1;
  max-width: 42px;
  border-radius: 3px;
  background: rgba(var(--color-brand-rgb), 0.065);
  color: var(--color-text-secondary);
}
.scale button.done {
  color: var(--gs-accent);
  font-weight: bold;
}
.scale button[aria-pressed='true'] {
  color: white;
  background: var(--gs-accent);
}
.budget {
  min-width: 0;
  padding: 0 10px 0 20px;
  border-left: 1px dashed var(--color-border);
}
.links:not(:empty) {
  margin-top: 5px;
  gap: 12px;
}
@container (max-width:820px) {
  .ledger {
    grid-template-columns: 1fr;
  }
  .budget {
    padding: 10px 0 0;
    border: 0;
    border-top: 1px dashed var(--color-border);
  }
  .growth {
    grid-template-columns: minmax(80px, 26%) 1fr;
  }
  .growth .yard-landmark {
    max-width: 160px;
  }
}
@container (max-width:580px) {
  .scroll-sheet {
    width: 3510px;
  }
  nav {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    width: 100%;
    gap: 10px 8px;
  }
  .atlas-nav .hs-filter-chip {
    min-height: 38px;
    padding-inline: 5px;
    overflow-wrap: anywhere;
  }
  .caption {
    gap: 4px;
    font-size: 11px;
  }
  .ledger {
    padding: 8px;
    gap: 8px;
  }
  .growth small {
    font-size: 11px;
  }
}
@container (max-width:320px) {
  nav {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (prefers-reduced-motion: reduce) {
  .site .yard-landmark {
    transition: none;
  }
}
</style>
