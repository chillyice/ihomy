<template>
  <section class="yard-studio">
    <div class="districts">
      <nav ref="districtNav" :aria-label="label('journey')">
        <button
          v-for="(district, i) in districts"
          :key="district.key"
          type="button"
          :disabled="!districtRows[i].length"
          :aria-pressed="site?.district === i"
          @click="pick(districtRows[i][0].code)"
        >
          {{ label(district.key) }}
        </button>
      </nav>
      <small>{{ label('built', { n: built, count: sites.length }) }}</small>
    </div>

    <div v-if="site" class="ledger" ref="ledger">
      <div class="visit">
        <div class="finder">
          <button type="button" :disabled="nearby.length < 2" :aria-label="label('previous')" @click="move(-1)">‹</button>
          <select :aria-label="label('find')" :value="selected.code" @change="pick($event.target.value)">
            <optgroup v-for="group in options" :key="group.key" :label="$t(group.title)">
              <option v-for="row in group.rows" :key="row.code" :value="row.code">
                {{ row.name }} · {{ row.level }}/{{ row.maxLevel }} {{ row.phaseText }}
              </option>
            </optgroup>
          </select>
          <button type="button" :disabled="nearby.length < 2" :aria-label="label('next')" @click="move(1)">›</button>
          <select :aria-label="label('filter')" :value="filter" @change="applyFilter($event.target.value)">
            <option v-for="(rows, key) in matches" :key="key" :value="key" :disabled="!rows.length">
              {{ label(key) }} · {{ rows.length }}
            </option>
          </select>
        </div>

        <div class="scene">
          <SitePreview :row="site.row" :level="isDecor ? site.row.level : level" />
          <span v-if="site.decor && (isDecor || site.decor.level || site.decor.phase)" class="ornament" :class="{ active: isDecor }">
            <YardLandmark :code="site.decor.code" :level="isDecor ? level : site.decor.level" :max-level="site.decor.maxLevel" />
            <YardActivity v-if="!isDecor || level === site.decor.level" :phase="site.decor.phase" />
          </span>
          <span class="inscription" aria-live="polite">
            <strong>{{ selected.name }}</strong>
            <small>{{ label(level === selected.level ? 'now' : 'see', { n: level }) }}</small>
          </span>
          <button class="door" type="button" :aria-label="label('enter', { name: site.row.name })" @click="emit('enter', entry)">
            <span>{{ label('walk') }} ›</span>
          </button>
        </div>

        <div class="scale">
          <button type="button" :disabled="level === 0" :aria-label="label('lower')" @click="preview = level - 1">−</button>
          <input
            type="range"
            min="0"
            :max="selected.maxLevel"
            @input="preview = $event.target.valueAsNumber"
            :value="level"
            :aria-label="label('preview')"
            :aria-valuetext="label('see', { n: level })"
          />
          <button type="button" :disabled="level === selected.maxLevel" :aria-label="label('higher')" @click="preview = level + 1">
            ＋
          </button>
          <button
            type="button"
            class="compare"
            :disabled="level === selected.level && level >= selected.maxLevel"
            @click="preview = level === selected.level ? level + 1 : null"
          >
            {{ label(level === selected.level ? 'after' : 'back') }}
          </button>
        </div>
        <small v-if="level !== selected.level" class="hint">{{ label('pricing', { n: selected.level }) }}</small>
      </div>

      <div class="budget">
        <YardBuild
          :key="selected.code"
          :row="selected"
          v-bind="{ inventory, busy, itemName, upgradeBuilding, hireWorker, investBuilding, coins }"
          @inspect="prepare"
        />
        <div class="links">
          <button v-if="partner" type="button" class="hs-mini" @click="pick(partner.code)">
            {{ label(isDecor ? 'house' : 'detail') }} · {{ partner.name }} {{ partner.phaseText }} ↗
          </button>
          <button v-if="short" type="button" class="hs-mini" :data-hs-item="short.item" @click="prepare(short.item)">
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
import { districts } from './yardMap'
import { useYardVisit } from './useYardVisit'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import SitePreview from './SitePreview.vue'
import YardBuild from './YardBuild.vue'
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
const emit = defineEmits(['enter', 'inspect', 'supply'])
const {
  sites,
  site,
  selected,
  matches,
  filter,
  visible,
  districtRows,
  nearby,
  partner,
  entry,
  preview,
  level,
  isDecor,
  pick,
  applyFilter,
  move,
} = useYardVisit(props)
const options = computed(() =>
  props.groups
    .map((group) => ({ ...group, rows: group.rows.filter((row) => visible.value.has(row.code)) }))
    .filter((group) => group.rows.length),
)
const built = computed(() => sites.value.filter((s) => s.row.level > 0).length)
const short = computed(() => !selected.value?.phaseText && selected.value?.materials?.find((m) => (props.inventory?.[m.item] || 0) < m.qty))
function prepare(item) {
  const row = selected.value
  const cost = row.materials.find((m) => m.item === item)
  if (row.phaseText || !cost || (props.inventory[item] || 0) >= cost.qty) return emit('inspect', item)
  emit('supply', item, supplyGoal('YARD', row.name, row.materials, row.code))
}
const ledger = ref(null)
const districtNav = ref(null)
function revealDistrict() {
  const nav = districtNav.value
  const active = nav?.querySelector('[aria-pressed="true"]')
  if (active && nav.scrollWidth > nav.clientWidth) nav.scrollLeft = active.offsetLeft + (active.offsetWidth - nav.clientWidth) / 2
}
function reveal() {
  revealDistrict()
  if (props.initialCode) ledger.value?.scrollIntoView({ block: 'nearest' })
}
onMounted(reveal)
watch(() => site.value?.district, revealDistrict, { flush: 'post' })
watch(
  () => props.initialCode,
  () => nextTick(reveal),
)

const { t: label } = useI18n({
  useScope: 'local',
  messages: {
    'zh-CN': {
      enter: '走进场地 · {name}',
      walk: '走进场地',
      journey: '营建区域',
      grove: '柿树小院',
      fields: '青篱村',
      quay: '芦湾渔村',
      mine: '金叶矿寨',
      forge: '百工渡',
      peaks: '练武峰',
      find: '选择场地或摆件',
      filter: '按营建状态筛选',
      all: '全部',
      working: '在建',
      ready: '可营建',
      previous: '上一处',
      next: '下一处',
      built: '已建成 {n} / {count} 处',
      now: '当前 · {n} 级',
      see: '预览 · {n} 级',
      preview: '预览各级外观',
      lower: '预览前一级',
      higher: '预览后一级',
      after: '看下一级',
      back: '看当前',
      pricing: '仅预览外观，营建仍按当前 {n} 级计算。',
      detail: '摆件',
      house: '所在场地',
      source: '找{name}',
    },
    en: {
      enter: 'Enter site · {name}',
      walk: 'Enter site',
      journey: 'Building districts',
      grove: 'Persimmon Yard',
      fields: 'Hedge Village',
      quay: 'Reed Village',
      mine: 'Goldleaf Mine',
      forge: 'Artisan Ferry',
      peaks: 'Summit',
      find: 'Select a site or decoration',
      filter: 'Filter by building status',
      all: 'All',
      working: 'In progress',
      ready: 'Ready',
      previous: 'Previous site',
      next: 'Next site',
      built: '{n} / {count} sites built',
      now: 'Current · Lv. {n}',
      see: 'Preview · Lv. {n}',
      preview: 'Preview by level',
      lower: 'Preview previous level',
      higher: 'Preview next level',
      after: 'Next level',
      back: 'Current',
      pricing: 'Preview only. Costs use your current level of {n}.',
      detail: 'Décor',
      house: 'Site',
      source: 'Find {name}',
    },
  },
})
</script>

<style scoped>
.yard-studio {
  container-type: inline-size;
  min-width: 0;
  color: var(--color-text);
  flex: none;
}
.districts,
nav,
.links,
.scale,
.inscription {
  display: flex;
  align-items: center;
  gap: 8px;
}
.districts {
  justify-content: space-between;
  flex-wrap: wrap;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--color-border);
}
.districts small,
.hint {
  color: var(--color-text-secondary);
  font-size: 13px;
}
nav {
  position: relative;
  overflow-x: auto;
  max-width: 100%;
  gap: 0;
}
.yard-studio :is(button, input, select) {
  min-height: 44px;
  cursor: pointer;
}
.yard-studio button:not(.hs-mini) {
  min-width: 44px;
  color: inherit;
  font: inherit;
  background: none;
  border: none;
}
.yard-studio button:disabled {
  opacity: 0.46;
  cursor: default;
}
.yard-studio :focus-visible {
  outline: 3px solid var(--gs-accent);
  outline-offset: -3px;
}
.districts nav button {
  position: relative;
  padding: 4px 14px;
  white-space: nowrap;
  flex: none;
}
.districts nav button:is([aria-pressed='true'], :hover:enabled) {
  color: var(--gs-accent);
  box-shadow: inset 0 -3px currentColor;
}
.ledger {
  display: grid;
  align-items: start;
  gap: clamp(12px, 2cqw, 28px);
  grid-template-columns: minmax(0, 1.35fr) minmax(330px, 1fr);
  scroll-margin-block: 70px;
}
.visit,
.budget {
  min-width: 0;
}
.finder {
  display: grid;
  grid-template-columns: 44px minmax(90px, 1fr) 44px auto;
  gap: 4px;
  margin-bottom: 9px;
}
.finder select {
  min-width: 0;
  font: inherit;
  color: inherit;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: var(--hs-radius, 6px);
  text-overflow: ellipsis;
  padding: 4px 8px;
}
.finder select:last-child {
  font-size: 13px;
}
.visit .finder button {
  font-size: 28px;
}
.scene {
  position: relative;
  isolation: isolate;
  border-radius: 12px;
  overflow: hidden;
  color: #fff3ce;
  box-shadow: var(--hs-inset);
}
.inscription {
  position: absolute;
  inset: 0 0 auto;
  flex-wrap: wrap;
  gap: 2px 14px;
  padding: clamp(10px, 2cqw, 22px) 16px 9%;
  background: linear-gradient(180deg, #102d26e8, transparent);
  text-shadow: 0 1px 5px #112c26;
}
.inscription strong {
  font: 600 clamp(20px, 3cqw, 30px)/1.2 var(--hs-font);
}
.inscription small {
  font-size: 14px;
}
.ornament {
  position: absolute;
  left: 26%;
  bottom: 3%;
  width: 21%;
  filter: drop-shadow(0 3px 4px #22160478);
}
.ornament.active {
  width: 35%;
  left: 21%;
}
.scene .door {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: flex;
  align-items: end;
  padding: 10px;
}
.door span {
  padding: 9px 16px;
  background: #193f38;
  border: 1px solid #e6c88b;
  border-radius: var(--hs-radius, 6px);
  font-weight: 600;
  box-shadow: 0 2px 8px #132a2377;
}
.scene .door:is(:hover, :focus-visible) span {
  background: #8e3627;
}
.scene .door:focus-visible {
  outline-color: #f7ddb3;
}
.scale {
  margin-top: 6px;
}
.scale input {
  min-width: 0;
  flex: 1;
  accent-color: var(--gs-accent);
  margin: 0;
}
.scale button:hover:enabled,
.scale button.compare {
  color: var(--gs-accent);
  font-weight: bold;
}
.links {
  flex-wrap: wrap;
  margin-top: 10px;
}
@container (max-width: 805px) {
  .ledger {
    grid-template-columns: minmax(0, 1fr);
  }
  .districts small {
    display: none;
  }
}
@container (max-width: 445px) {
  .finder {
    grid-template-columns: 44px minmax(0, 1fr) 44px minmax(84px, 34%);
    gap: 0;
    font-size: 13px;
  }
  .finder select {
    padding-inline: 3px;
  }
  .scale {
    gap: 4px;
  }
  .inscription {
    padding: 8px 10px 12%;
  }
  .door span {
    font-size: 13px;
    padding: 8px 11px;
  }
  .ornament.active {
    bottom: 11%;
  }
}
</style>
