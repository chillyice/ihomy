<template>
  <section class="atlas">
    <div class="atlas-nav">
      <nav :aria-label="label('journey')">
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
    <div
      class="district-map"
      :class="{ mine: districts[chapter].key === 'mine', peak: districts[chapter].key === 'peaks' }"
      :key="chapter"
      :style="{ backgroundImage: 'url(' + landscapes[districts[chapter].key] + ')' }"
      :aria-label="label(districts[chapter].key)"
      role="group"
    >
      <div v-for="site in visibleSites" :key="site.code" class="plot" :style="plotStyle(site)">
        <button type="button" class="site" :aria-pressed="selected?.code === site.code" :title="site.row.name" @click="pick(site.code)">
          <MapFigure
            class="facility"
            :class="{ training: isTraining(site.code) }"
            :code="site.code"
            :level="site.row.level"
            :phase="site.row.phase"
          />

          <span v-if="site.row.phaseText" class="flag">{{ label('working') }}</span>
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
    <div class="caption">
      <span>{{ label('built', { n: built, count: sites.length }) }}</span>
      <span>{{ label('drag') }}</span>
    </div>
    <div v-if="selected" class="ledger" ref="ledger">
      <div class="growth">
        <div class="compare">
          <SitePreview :row="selected" :level="selected.level" :title="label('now', { n: selected.level })" />
          <SitePreview
            v-if="compareLevel !== selected.level"
            :row="selected"
            :level="compareLevel"
            :title="label('see', { n: compareLevel })"
          />
        </div>
        <div>
          <div class="scale" role="group" :aria-label="label('try')">
            <button
              v-for="(_, i) in selected.maxLevel + 1"
              type="button"
              :key="i"
              :aria-pressed="i === compareLevel"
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
          v-bind="{ inventory, busy, itemName, upgradeBuilding, hireWorker, investBuilding, coins }"
          @inspect="prepare"
        />
        <div class="links">
          <button type="button" class="enter-site" v-if="siteDestination(selected)" @click="emit('enter', siteDestination(selected))">
            {{ label('enter', { name: selected.name }) }} ↗
          </button>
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
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { districts, height, width, locateSites } from './yardMap'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import { isTraining, trainingPlots, portraitPlots } from './trainingPeak'
import { landscapes } from './yardLandscape'
import SitePreview from './SitePreview.vue'
import { siteDestination } from './siteGrowth'
import YardBuild from './YardBuild.vue'

import YardActivity from './YardActivity.vue'
import MapFigure from './MapFigure.vue'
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
const emit = defineEmits(['enter', 'inspect', 'supply'])
function prepare(item) {
  const row = selected.value
  if (row.phaseText || (props.inventory[item] || 0) >= row.materials.find((m) => m.item === item)?.qty) return emit('inspect', item)
  emit('supply', item, supplyGoal('YARD', row.name, row.materials, row.code))
}
const { t: label } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      enter: '进入{name}',
      journey: '场地地图',
      grove: '柿树小院',
      fields: '青篱村',
      quay: '芦湾渔村',
      mine: '金叶矿寨',
      forge: '百工渡',
      peaks: '练武峰',
      find: '寻址',
      working: '在建',
      built: '已建成 {n} / {count} 处',
      drag: '切换区域，点场地查看，点 ＋ 添摆件',
      now: '当前 · {n} 级',
      see: '预览 · {n} 级',
      try: '点等级看外观，建造按当前等级结算',
      back: '看当前',
      detail: '摆件',
      house: '所在场地',
      source: '找{name}',
    },
    en: {
      enter: 'Enter {name}',
      journey: 'Facility maps',
      grove: 'Persimmon Yard',
      fields: 'Hedge Village',
      quay: 'Reed Village',
      mine: 'Goldleaf Mine',
      forge: 'Artisan Ferry',
      peaks: 'Summit',
      find: 'Find',
      working: 'Building',
      built: '{n} / {count} built',
      drag: 'Switch regions, select a site or use + for décor',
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
const sites = computed(() => locateSites(props.buildingRows))
const built = computed(() => sites.value.filter((site) => site.row.level > 0).length)
const ledger = ref(null)
const code = ref(props.initialCode || props.buildingRows.find((row) => row.phaseText)?.code || '')
const selected = computed(() => props.buildingRows.find((row) => row.code === code.value) || props.buildingRows[0])
const short = computed(() => !selected.value?.phaseText && selected.value?.materials?.find((m) => (props.inventory?.[m.item] || 0) < m.qty))
const location = computed(() => sites.value.find((site) => site.code === selected.value?.code || site.decor?.code === selected.value?.code))
const partner = computed(() => (selected.value?.group === 'DECOR' ? location.value?.row : location.value?.decor))
const preview = ref(null)
const compareLevel = computed(() => preview.value ?? Math.min(selected.value.level + 1, selected.value.maxLevel))
watch(
  () => props.initialCode,
  (key) => {
    if (key) pick(key, true)
  },
)
watch([() => selected.value?.level, () => Boolean(selected.value?.phaseText)], () => {
  preview.value = null
})
const chapter = computed(() => location.value?.district ?? 0)
const visibleSites = computed(() => sites.value.filter((s) => s.district === chapter.value))
function plotStyle(site) {
  if (!isTraining(site.code)) return { left: (site.x / width) * 100 + '%', top: (site.y / height) * 100 + '%' }
  const [x, y, size] = trainingPlots[site.code]
  const [px, py, small] = portraitPlots[site.code]
  return { '--x': x + '%', '--y': y + '%', '--size': size + '%', '--px': px + '%', '--py': py + '%', '--small': small + '%' }
}
function pick(key, scroll = true) {
  code.value = key
  preview.value = null
  if (scroll) nextTick(() => ledger.value?.scrollIntoView({ block: 'nearest' }))
}
function visit(i) {
  pick(districts[i].codes[0], false)
}
onMounted(() => {
  if (props.initialCode) ledger.value?.scrollIntoView({ block: 'nearest' })
})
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
.district-map {
  position: relative;
  aspect-ratio: 2.55;
  isolation: isolate;
  background: center / cover;
  border-radius: 16px;
  box-shadow: inset 0 0 28px #34261373;
  overflow: hidden;
}
.plot {
  position: absolute;
  width: 15%;
  transform: translate(-50%, -78%);
}
.district-map.peak {
  aspect-ratio: 16/9;
}
.peak .plot {
  --px: var(--x);
  --py: var(--y);
  --small: var(--size);
  left: var(--x);
  top: var(--y);
  width: var(--size);
  transform: translate(-50%, -92.7%);
}
.peak .site .facility {
  margin: 0;
}
.district-map.peak .site .plaque {
  top: 98%;
  font: 400 clamp(14px, 1.65cqw, 21px)/1.2 var(--hs-font);
  color: #fff1cd;
  text-shadow: 0 1px 3px #20160a;
  background: none;
  border: 0;
  border-radius: 0;
  box-shadow: none;
  padding: 3px 14px;
}
.peak .site .plaque::before {
  content: '';
  position: absolute;
  inset: -3px 0;
  z-index: -1;
  background: #302316e6;
  mask: var(--hs-ink-ribbon);
}
.peak .site .plaque em {
  color: #fff2cb;
  background: #912e1c;
}
.peak .site:is(:hover, [aria-pressed='true']) .plaque::before {
  background: #993722;
}
@container (max-width:680px) {
  .peak.district-map {
    aspect-ratio: 3/5;
    background: url('../../../assets/games/homestead/landscape/peaks-portrait.webp') center / 100% 100% !important;
  }
  .peak .plot {
    left: var(--px);
    top: var(--py);
    width: var(--small);
  }
  .district-map:not(.peak) {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 18px 4px;
    aspect-ratio: auto;
    padding: 16px 5px 28px;
    align-items: center;
  }
  .district-map:not(.peak) .plot {
    position: relative;
    left: auto !important;
    top: auto !important;
    width: min(78%, 136px);
    justify-self: center;
    transform: none;
  }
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

.ledger .growth {
  align-self: start;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
  min-width: 0;
}
.compare {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 7px;
}
.compare > :only-child {
  grid-column: 1/-1;
  width: 60%;
  justify-self: center;
}
.ledger {
  scroll-margin-block: 90px 94px;
}
.ledger .scale button {
  min-height: 32px;
}
.ledger .links .enter-site {
  color: #fff3ce;
  background: #204640;
  padding: 8px 12px;
  border-radius: 8px;
}
.site {
  pointer-events: none;
}
.site .plaque,
.site .flag {
  pointer-events: auto;
}
.site .facility {
  width: 100%;
  margin-top: -17%;
  margin-bottom: -7%;
}
.site[aria-pressed='true']:before {
  display: none;
}
.district-map.mine {
  background-size: 304% 304%;
  background-position: 99.5% 0.5%;
}
.district-map .plot:only-child {
  grid-column: 1/-1;
}
</style>
