<template>
  <div
    ref="root"
    tabindex="-1"
    class="atlas"
    :data-lettering="settings.lettering"
    :class="{ quiet, han: locale.startsWith('zh') }"
    @keydown.esc.stop="back"
  >
    <div
      :inert="open || !!menu || sites"
      ref="viewport"
      class="view"
      :class="{ 'peak-ground': training, miniature: w < 720, overland: id === 'world', regional: regions.includes(id) || id === 'river' }"
      @wheel.prevent="zoom($event.deltaY < 0 ? 1.14 : 1 / 1.14, $event)"
      @pointerdown="down"
      @pointermove="move"
      @pointerup="up"
      @pointercancel="up"
      @lostpointercapture.self="up"
    >
      <img v-if="z < 1 || (training && (h < height || w < width))" class="ink-backdrop" alt="" :src="art" />
      <div ref="canvas" class="canvas" :class="{ 'yard-portrait': width < height && yardScenes.includes(id) && z < 1 }">
        <div class="land" :style="geometry">
          <img :key="id" :src="art" :style="crop" alt="" draggable="false" />
          <TerrainArt v-if="raisedEdge" :art="art" :crop="crop" :world="id === 'world'" :edge="raisedEdge" />
          <div
            :style="{ left: portraitSite }"
            class="scene-site"
            v-if="site && ((!kitchen && site.level) || site.phase || decor?.level || decor?.phase)"
            :key="site.code + site.level"
          >
            <YardLandmark v-if="!kitchen && (site.level || site.phase)" :code="site.code" :level="site.level" :max-level="site.maxLevel" />
            <YardLandmark v-if="decor?.level" class="site-decor" :code="decor.code" :level="decor.level" :max-level="1" />
            <span v-if="site.phase || decor?.phase" class="scaffolding" aria-hidden="true"></span>
            <YardActivity :phase="site.phase || decor?.phase" />
          </div>
          <PaintedActor v-if="id === 'home' && !open && !action && !activity && !battle" skill="greeting" class="yard-guest" />
          <PaintedActor v-if="workingScene && !open" class="field-worker" :skill="action.skill" :paused="activity?.paused" />
          <div v-if="immersed && !orderMode && !activity?.paused" class="ambient" :class="id" aria-hidden="true">
            <i v-for="n in 9" :key="n" :style="{ '--n': n }" />
          </div>
          <svg
            v-if="hasTerrain"
            class="borders"
            :viewBox="id === 'world' ? '0 0 660 371' : '0 0 400 225'"
            preserveAspectRatio="none"
            aria-hidden="true"
          >
            <path v-if="id === 'waters'" class="map-road" d="M63 87Q126 58 197 87T332 87Q303 127 202 117T63 177Q128 144 197 177T332 177" />
            <path
              v-for="[, , key, to] of entries"
              :key="key"
              :d="outlines[key]"
              :class="{ fog: locks[key] && hover !== key }"
              @pointerenter="pointAt(key, $event)"
              @pointerleave="hover = ''"
              @click="choose(to || key)"
            />
          </svg>
          <template v-if="figures">
            <MapFigure
              v-for="[a, b, key, to] of entries"
              :key="id + key"
              class="place-art"
              :class="{ training, dense: id === 'town', portrait: portraitTown }"
              :style="{
                left: a + '%',
                top: b + '%',
                width: training ? (portraitTown ? portraitPlots : trainingPlots)[key][2] + '%' : undefined,
              }"
              :code="training ? key : mapSite(to || key, buildings)?.code"
              @pointerenter="training && pointAt(key, $event)"
              @pointerleave="training && (hover = '')"
              :level="mapSite(to || key, buildings)?.level"
              :phase="mapSite(to || key, buildings)?.phase"
              :icon="mapIcon(key, to)"
              :lit="hover === key"
              @click="!quiet && choose(to || key)"
            />
          </template>
          <div class="light" :class="[sky.light, sky.season, { indoor: id === 'chamber' }]" aria-hidden="true"></div>
          <button
            v-show="!menu && !quiet && !sites && !list && !orderMode && !immersed"
            v-for="[a, b, key, to] of entries"
            :key="key"
            class="pin"
            @pointerenter="pointAt(key, $event)"
            @pointerleave="hover = ''"
            @blur="hover = ''"
            :class="{
              lifted: (training || raisedEdge) && hover === key,
              training,
              plotted: figures && !training,
              major: id === 'world',
              inscription: training || (!figures && !site),
              danger: to?.startsWith('d:') || to?.startsWith('w:'),
            }"
            :style="{ left: a + '%', top: b + '%' }"
            @focus="focusPin(key, a, b, $event)"
            @click="choose(to || key)"
          >
            <small v-if="marker(to || key)" class="marker">{{ marker(to || key) }}</small>
            <span v-if="id === 'world'" class="stamp">{{ regionStamp(key) }}</span>
            <span class="place-text">{{
              to?.startsWith('site:') && site ? t('upgrade') + ' · ' + site.level + '/' + site.maxLevel : t(key)
            }}</span
            ><span v-if="figures && mapSite(to || key, buildings)" class="rank-mark">
              <template v-if="!training">· </template>{{ mapSite(to || key, buildings).level
              }}<template v-if="mapSite(to || key, buildings).phase"> · {{ t('construction') }}</template></span
            ><small v-if="levels[key]" :class="locks[key] ? 'gate' : 'region-level'">{{ levelLabel(key) }}</small>
          </button>
        </div>
      </div>
      <div
        v-if="id !== 'chamber' && (sky.weather !== 'clear' || sky.season === 'autumn' || sky.season === 'spring')"
        class="weather"
        :class="sky.weather === 'clear' ? sky.season : sky.weather"
        aria-hidden="true"
      >
        <i
          v-for="i in 36"
          :key="i"
          :style="{ '--x': ((i * 37) % 101) + '%', '--delay': -(i * 0.71) + 's', '--rate': 0.7 + (i % 5) * 0.16 }"
        ></i>
      </div>
      <div class="mist" ref="mist"></div>
    </div>
    <button v-if="quiet" class="restore" @click="quiet = false">‹ {{ t('exitScene') }}</button>
    <template v-else>
      <div v-if="!open && !sites && !menu" class="top">
        <div class="identity">
          <div class="status">
            <button class="portrait" :aria-label="t('profile')" @click="profileOpen = true">
              <HomesteadCharacter portrait :tiles="[]" />
            </button>
            <button class="readout" @click="profileOpen = true">
              <strong
                >{{ player }}
                <small :aria-label="$t('games.homestead.coins') + money"
                  ><MaterialIcon code="COIN" class="coin" /> {{ money }}</small
                ></strong
              >
              <span v-for="bar in bars" :key="bar.code" class="meter" :class="bar.code">
                <i :style="{ transform: `translateX(${100 * (bar.value / bar.max - 1)}%)` }"></i>{{ t(bar.code) }} {{ bar.value }} /
                {{ bar.max }}</span
              >
            </button>
            <button class="task" @click="resume">
              <small
                ><span>{{ activity?.name || (battle ? t('battle') : t('idle')) }}</span>
                <b v-if="activity?.paused">{{ t('paused') }}</b>
                <b v-if="activity || battle">{{ remainingRuns(head, t) }}</b></small
              >
              <WorkProgress v-if="timer && activity" :timer="timer" :label="activity.name" />
            </button>
          </div>
          <AtlasProfile
            v-model="profileOpen"
            :working="activity?.skill"
            @visit="emit('visit', $event)"
            :player="player"
            :skills="skills"
            :work="activity?.name || (battle ? t('battle') : t('idle'))"
          />
          <TransitionGroup tag="div" name="loot" class="loot" aria-live="polite" aria-relevant="additions text">
            <div v-for="g in gains" :key="g.id" class="loot-item">
              <MaterialIcon :code="g.money ? 'COIN' : g.code" />
              <span class="loot-name">{{ g.name }}</span>
              <b>+{{ g.qty }}</b>
            </div>
          </TransitionGroup>
        </div>
        <button v-if="buffs.length" class="buff" @click="showBuff = !showBuff">
          {{ buffs[0].name }} · {{ buffs[0].leftText }} {{ buffs.length > 1 ? '+' + (buffs.length - 1) : '' }}
        </button>
        <div class="tools">
          <button v-if="history.length" @click="back">‹ {{ t('back') }}</button
          ><button @click="toggleMap">{{ mapMode && history.length ? t('close') : t('map') }}</button>
        </div>
      </div>
      <div v-if="open || sites || menu" class="journal-mask" aria-hidden="true" @click="closeOverlay"></div>
      <template v-if="!open">
        <div v-if="!orderMode" class="controls" v-show="!sites && !menu">
          <button @click="list = !list">{{ t('list') }}</button><button :aria-label="t('plus')" @click="zoom(1.25)">＋</button
          ><button @click="reset">{{ t('reset') }}</button><button :aria-label="t('minus')" @click="zoom(0.8)">－</button>
        </div>
        <button v-if="project && !menu && !sites && !list && !orderMode" class="site-clock" @click="choose('site:' + project.code)">
          <strong>{{ project.name }} · {{ project.phaseText }}</strong>
          <small>{{ project.finishText }}</small>
          <WorkProgress v-if="project.timer" :timer="project.timer" :label="project.name" />
        </button>
        <div
          v-if="sites"
          role="dialog"
          aria-modal="true"
          :aria-label="t('siteList')"
          :class="{ compact: siteGroups[siteFilter].length < 4 }"
          class="choices sites"
        >
          <div class="panel-heading">
            <strong>{{ t('siteList') }}</strong
            ><button ref="siteClose" :aria-label="t('close')" @click="closeOverlay">×</button>
          </div>
          <div class="site-filters">
            <button v-for="(rows, key) in siteGroups" :key="key" :aria-pressed="siteFilter === key" @click="siteFilter = key">
              {{ t(key) }} · {{ rows.length }}
            </button>
          </div>
          <button @click="openYard">{{ t('build') }} ›</button>
          <button
            :class="{ ready: row.ok || row.alternate?.ok }"
            v-for="row in siteGroups[siteFilter]"
            :key="row.code"
            @click="choose('site:' + row.code)"
          >
            <span v-if="kitchenScene(row, row.level)" class="preview"
              ><img :src="kitchenScene(row, row.level)" alt="" /><template v-if="!row.maxed"
                >→<img :src="kitchenScene(row, row.level + 1)" alt="" /></template
            ></span>
            <span v-else class="preview"
              ><YardLandmark :code="row.code" :level="row.level" :max-level="row.maxLevel" /><template v-if="!row.maxed"
                >→<YardLandmark :code="row.code" :level="row.level + 1" :max-level="row.maxLevel" /></template
            ></span>
            {{ row.name }} · {{ row.level }} / {{ row.maxLevel
            }}<small class="site-status" v-if="row.phaseText || row.ok || row.alternate?.ok">{{ row.phaseText || t('available') }}</small>
          </button>
        </div>
        <div v-else-if="list" class="choices">
          <button v-for="[, , key, to] in entries" :key="key" @click="choose(to || key)">
            {{ placeName(key) }}<small v-if="levels[key]">{{ levelLabel(key) }}</small
            ><small v-if="marker(to || key)">{{ marker(to || key) }}</small>
          </button>
        </div>
        <div v-if="yardScenes.includes(id) && !sites && !orderMode && !immersed && !menu && !list" class="title yard-switch">
          <button v-for="room in yardScenes" :key="room" type="button" :aria-pressed="room === id" @click="choose(room)">
            {{ t(room === 'home' ? 'courtyard' : room) }}
          </button>
        </div>
        <strong v-else-if="!sites && !orderMode && !immersed && !yardScenes.includes(id)" class="title"
          >— {{ placeName(tile?.title || id) }} —</strong
        >
      </template>
      <div v-if="showBuff && !open" class="choices effects">
        <button v-for="b in buffs" :key="b.item + b.target" @click="showBuff = false">
          {{ b.name }} · {{ b.effect }} · {{ b.timeLeft }}
        </button>
      </div>
      <slot v-if="!menu && !sites" :scene="id" :on-site="immersed" />
      <nav>
        <button
          :class="{ 'is-current': open && pane === key }"
          v-for="key in dock"
          :key="key"
          @click="key === 'yard' ? home() : choose(key)"
        >
          <img :src="yardPageArt[key.toUpperCase()]" alt="" />{{ t(key) }}
        </button>
        <button type="button" class="extras" :aria-expanded="!!menu" @click="toggleMenu"><Grid />{{ t('more') }}</button>
      </nav>
      <aside v-if="menu" class="extras-pane" role="dialog" aria-modal="true" :aria-label="t(menu)">
        <div class="panel-heading">
          <button v-if="menu === 'settings'" ref="backButton" @click="back">‹ {{ t('more') }}</button>
          <strong>{{ t(menu) }}</strong>
          <button ref="menuClose" :aria-label="t('close')" @click="closeOverlay">×</button>
        </div>
        <template v-if="menu === 'more'">
          <div class="shortcuts">
            <button v-for="key in ['CODEX', 'HONORS', 'siteList', 'RIVER', 'SHOP', 'EXPLORE', 'DUNGEON']" :key="key" @click="choose(key)">
              {{ t(key === 'siteList' ? 'YARD' : key) }}
            </button>
            <button ref="settingsButton" @click="switchMenu('settings')">{{ t('settings') }}</button>
          </div>
          <button v-if="queueCount" @click="menuAction('queue')">
            {{ $t('games.homestead.queue.short', { n: queueCount, max: queueSlots }) }}
          </button>
          <button v-if="repeatable" @click="menuAction('repeat')">
            {{ $t('games.homestead.queue.repeat') }}
          </button>
          <button v-if="activity" @click="resume">{{ t('returnJob') }} · {{ activity.name }}</button>
        </template>
        <template v-else>
          <div ref="settingsHost" class="settings-actions"></div>
          <div class="sky-options">
            <label v-for="(values, key) in options" :key="key"
              >{{ t(key)
              }}<select v-model="settings[key]">
                <option v-for="val in values" :key="val" :value="val">{{ t(val) }}</option>
              </select></label
            >
          </div>
          <small>{{ t('seasonHint') }}</small>
          <button class="scenic" @click="scenery">{{ t('fullScene') }}</button>
        </template>
      </aside>
    </template>
  </div>
</template>
<script setup>
import { computed, ref, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import portraitPeak from '../../../assets/games/homestead/landscape/peaks-portrait.webp'
import peaks from '../../../assets/games/homestead/landscape/peaks.webp'
import { trainingPlots, portraitPlots } from './trainingPeak'
import orchard from '../../../assets/games/homestead/landscape/grove.webp'
import { remainingRuns } from './sceneWork'
import TerrainArt from './TerrainArt.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
import MapFigure from './MapFigure.vue'
import { villageTiles, terrainEdge, mapIcon, mapSite } from './villages'
import { climateAt, gateFor, routePin, workLocation } from './atlasJourney'
import { yardPageArt } from './yardPageArt'
import { vitalBars } from './currentWorkBattle'
import { Grid } from '@element-plus/icons-vue'
import { gsap } from 'gsap'
import { atlasMessages } from './atlasMessages'
import AtlasProfile from './AtlasProfile.vue'
import MaterialIcon from './MaterialIcon.vue'
import PaintedActor from './PaintedActor.vue'
import { ElMessage } from '@/utils/overlayFeedback'
import { kitchenScene, siteSkill, siteInterior, projectUpdates } from './siteGrowth'
import YardActivity from './YardActivity.vue'
import YardLandmark from './YardLandmark.vue'
import { sceneForTarget, sceneTile, points, regions, maps, yardScenes, locate, jobTier, encounterTier, areaOf } from './sceneAtlas'
import WorkProgress from './WorkProgress.vue'
const props = defineProps({
  skillName: Function,
  skills: { type: Array, default: () => [] },
  pane: String,
  open: Boolean,
  queueCount: Number,
  queueSlots: Number,
  repeatable: Boolean,
  orderMode: String,
  fieldWork: Boolean,
  activity: Object,
  player: String,
  battle: Object,
  timer: Object,
  head: Object,
  buffs: Array,
  action: Object,
  vitals: Object,
  arenaClock: Number,
  gains: Array,
  money: [String, Number],
  jobs: Array,

  buildings: { type: Array, default: () => [] },
})
const emit = defineEmits(['visit', 'close', 'resume', 'hide-order', 'queue', 'repeat'])
const { t, locale } = useI18n({ useScope: 'local', messages: atlasMessages })
const dock = ['yard', 'BAG', 'GEAR', 'QUEST', 'SKILLS']
const profileOpen = ref(false)
const bars = computed(() => (props.vitals?.maxHp ? vitalBars(props.vitals, props.arenaClock) : []))
const levels = computed(() =>
  id.value === 'world' ? Object.fromEntries(regions.map((key) => [key, gateFor(key, props.jobs)])) : locks.value,
)
function levelLabel(key) {
  const skill = key.startsWith('ZONE_') ? key.split('_')[1] : ''
  const level = t('fogGate', { n: levels.value[key] })
  return skill ? (props.skillName?.(skill) || t('mapSkills.' + skill)) + ' ' + level : level
}
const images = import.meta.glob('../../../assets/games/homestead/atlas/*.webp', { eager: true, import: 'default' })
const battleTier = computed(() => encounterTier(props.battle?.region))
const activeTier = () => battleTier.value || jobTier(props.action, props.jobs)
const start = () =>
  props.battle
    ? areaOf(activeTier())
    : !props.action && props.activity
      ? sceneTile(props.activity.skill || '')
        ? props.activity.skill
        : 'town'
      : locate(props.action, props.jobs)
const id = ref(start()),
  history = ref([]),
  list = ref(false),
  showBuff = ref(false)
const site = computed(() => {
  const skill = siteSkill(id.value)
  return skill && props.buildings?.find((row) => row.group === 'YARD' && row.skill === skill)
})
const decor = computed(() => site.value && props.buildings.find((r) => r.group === 'DECOR' && r.skill === site.value.skill))
const project = computed(() => (site.value?.phase ? site.value : decor.value?.phase ? decor.value : null))
watch(
  () => props.buildings,
  (rows, prev) => {
    const done = projectUpdates(prev, rows || [])
    if (done.length) ElMessage.success(t('siteDone', { name: done.map((r) => r.name + ' · ' + r.level).join('、') }))
  },
)
const settingsHost = ref(null)
const settingsButton = ref(null)
const backButton = ref(null)
const menu = ref(''),
  quiet = ref(false),
  hover = ref(''),
  now = ref(new Date())
const options = {
  lettering: ['brush', 'seal', 'wash'],
  atmosphere: ['auto', 'day', 'dawn', 'dusk', 'night'],
  weather: ['auto', 'clear', 'rain', 'snowfall'],
  season: ['auto', 'spring', 'summer', 'autumn', 'winter'],
}
const settings = ref({ lettering: 'brush', atmosphere: 'auto', weather: 'auto', season: 'auto' })
try {
  const saved = JSON.parse(localStorage.getItem('homestead.sky') || '{}')
  for (const [key, allowed] of Object.entries(options)) if (allowed.includes(saved[key])) settings.value[key] = saved[key]
} catch {}
watch(
  settings,
  (val) => {
    try {
      localStorage.setItem('homestead.sky', JSON.stringify(val))
    } catch {}
  },
  { deep: true },
)
const sky = computed(() => {
  const s = settings.value,
    climate = climateAt(now.value, s.weather)
  return {
    ...climate,
    light: s.atmosphere === 'auto' ? climate.light : s.atmosphere,
    season: s.season === 'auto' ? climate.season : s.season,
  }
})
let clock
const origin = computed(() => [...history.value].reverse().find((item) => !maps.includes(item.id))?.id || 'home')
const workplace = computed(() =>
  battleTier.value ? areaOf(battleTier.value) : workLocation(props.action, props.jobs, props.activity?.skill),
)
function regionStamp(key) {
  const rank = regions.indexOf(key) + 1
  if (key === 'river') return t('hub')
  return rank ? t('tier', { n: locale.value.startsWith('zh') ? '一二三四五六七八九'[rank - 1] : rank }) : ''
}
function placeName(key) {
  const stamp = regionStamp(key)
  return stamp ? stamp + ' · ' + t(key) : t(key)
}
function marker(destination) {
  if (!mapMode.value) return ''
  const working =
    (workplace.value && routePin(id.value, workplace.value) === destination) ||
    (battleTier.value && destination === 'd:' + props.battle.region.replace(/_DEEP$/, ''))
  if (working) return routePin(id.value, origin.value) === destination ? t('journey') + ' · ' + t('atWork') : t('atWork')
  if (routePin(id.value, origin.value) === destination) return t('journey')
  return ''
}
const siteClose = ref(null)
const menuClose = ref(null)
function closeOverlay() {
  menu.value = ''
  sites.value = false
  if (props.open) emit('close')
}
function menuAction(action) {
  menu.value = ''
  emit(action)
}
function toggleMenu() {
  if (props.open) emit('close')
  if (props.orderMode) emit('hide-order')
  sites.value = list.value = showBuff.value = false
  menu.value = menu.value ? '' : 'more'
  if (menu.value) nextTick(() => menuClose.value?.focus({ preventScroll: true }))
}
function switchMenu(page) {
  menu.value = page
  nextTick(() => (page === 'settings' ? backButton : settingsButton).value?.focus())
}
function scenery() {
  menu.value = ''
  quiet.value = true
  nextTick(() => root.value.focus({ preventScroll: true }))
}
function pointAt(key, event) {
  if (event.pointerType !== 'touch' && !event.buttons) hover.value = key
}
function focusPin(key, a, b, e) {
  if (e.target.matches(':focus-visible')) hover.value = key
  reveal(a, b, e)
}
const training = computed(() => id.value === 'dojo')
const figures = computed(
  () => (training.value || id.value === 'estate' || Object.hasOwn(villageTiles, id.value)) && !['waters', 'school'].includes(id.value),
)
const locks = computed(() =>
  mapMode.value ? Object.fromEntries(entries.value.map((row) => [row[2], gateFor(row[2], props.jobs, props.skills)])) : {},
)
const entries = computed(() => {
  const group = points(id.value)
  if (portraitTown.value)
    return group.map(([, , key, to], i) => {
      if (training.value) {
        const [x, y] = portraitPlots[key]
        return [x, y, key, to]
      }
      const cols = group.length > 8 ? 3 : 2
      const rows = Math.ceil(group.length / cols)
      const last = i === group.length - 1 && group.length % cols === 1
      return [
        last ? 45 : cols === 3 ? 17 + 28 * (i % 3) : 25 + 39 * (i % 2),
        rows === 1 ? 52 : 26 + (51 * Math.floor(i / cols)) / (rows - 1),
        key,
        to,
      ]
    })
  if (!site.value) return group
  let rest = group.filter((p) => !p[3]?.startsWith('site:'))
  if (width.value < height.value) {
    if (kitchen.value) rest = rest.map(([, y, key, to]) => [focusPoint() * 100, y, key, to])
    if (project.value?.code === site.value.code) return rest
    return [...rest, [focusPoint() * 100, 40, 'upgrade', 'site:' + site.value.code]]
  }
  return rest.length === group.length ? [...rest, [76, 62, 'upgrade', 'site:' + site.value.code]] : group
})
const immersed = computed(
  () => !!props.action && props.fieldWork && !props.action.battle && !props.orderMode && id.value === start() && !list.value,
)
const mapMode = computed(() => maps.includes(id.value))
const hasTerrain = computed(
  () =>
    (mapMode.value || yardScenes.includes(id.value)) &&
    !figures.value &&
    !props.orderMode &&
    !quiet.value &&
    !menu.value &&
    !sites.value &&
    !list.value &&
    !immersed.value,
)
const outlines = computed(() =>
  hasTerrain.value ? Object.fromEntries(entries.value.map(([a, b, key]) => [key, terrainEdge(id.value, key, a, b)])) : {},
)
const raisedEdge = computed(() => outlines.value[hover.value] || '')
const siteFilter = ref('allSites')
const siteGroups = computed(() => ({
  allSites: props.buildings.filter((r) => r.group === 'YARD'),
  currentProjects: props.buildings.filter((r) => r.phase),
  readySites: props.buildings.filter((r) => r.ok || r.alternate?.ok),
}))
const sites = ref(false)
const workingScene = computed(() => props.fieldWork && !!props.action && id.value === start())
const tile = computed(() => {
  if (Object.hasOwn(villageTiles, id.value)) return { sheet: 'villages', index: villageTiles[id.value], title: id.value }
  if (workingScene.value && id.value === 'mulberry') return sceneTile('z:WOOD:1')
  if (workingScene.value && id.value === 'pond') return sceneTile('z:FISHING:1')
  if (site.value && (id.value !== 'wood' || workingScene.value || site.value.level >= 5)) {
    const interior = siteInterior(site.value.skill, site.value.level)
    if (interior) return interior
  }
  return sceneTile(id.value)
})
const kitchen = computed(() => kitchenScene(site.value, site.value?.level))
const crop = computed(() => {
  if (training.value || kitchen.value) return {}
  if (!tile.value) return {}
  const n = tile.value.index
  const ratio = portraitTown.value ? (height.value * 16) / (9 * width.value) : 1
  return {
    position: 'absolute',
    width: 303 * ratio + '%',
    height: '303%',
    left: 50 - 101 * ratio * ((n % 3) + 0.5) + '%',
    top: -101 * Math.floor(n / 3) - 0.5 + '%',
  }
})
const art = computed(() => {
  if (kitchen.value) return kitchen.value
  if (training.value) return portraitTown.value ? portraitPeak : peaks
  if (id.value === 'estate') return orchard
  let key = id.value === 'bamboo' ? 'hunt' : id.value

  if (tile.value) key = tile.value.sheet === 'villages' ? 'villages' : 'set-' + tile.value.sheet
  return images['../../../assets/games/homestead/atlas/' + key + '.webp']
})
const root = ref(),
  viewport = ref(),
  canvas = ref(),
  mist = ref()
const width = ref(0),
  height = ref(0),
  x = ref(0),
  y = ref(0),
  z = ref(1)
const portraitTown = computed(() => figures.value && width.value < height.value)
const baseWidth = computed(() => Math.max(width.value, (height.value * 16) / 9))
const minZoom = computed(() =>
  (id.value === 'world' || regions.includes(id.value) || yardScenes.includes(id.value) || id.value === 'river') && baseWidth.value
    ? Math.min(width.value, (height.value * 16) / 9) / baseWidth.value
    : 1,
)
const w = computed(() => {
  if (training.value) {
    const span = portraitTown.value ? Math.min(width.value, height.value * 0.57) : Math.min(baseWidth.value, width.value * 1.1)
    return span * z.value
  }
  return (portraitTown.value ? width.value : baseWidth.value) * z.value
})
const h = computed(() => {
  if (training.value && portraitTown.value) return height.value * z.value
  return portraitTown.value ? height.value * z.value : (w.value * 9) / 16
})
const geometry = computed(() => ({
  width: w.value + 'px',
  height: h.value + 'px',
  transform: 'translate(-50%,-50%) translate(' + x.value + 'px,' + y.value + 'px)',
}))
function clamp() {
  const limit = (v, d) => (d <= 0 ? 0 : Math.min(d, Math.max(-d, v)))
  x.value = limit(x.value, (w.value - width.value) / 2)
  y.value = limit(y.value, (h.value - height.value) / 2)
}
function focusPoint() {
  if (kitchen.value) return 0.25
  if (workingScene.value) return 0.5
  const focus = { home: 0.45, chamber: 0.75, outskirts: 0.24, bamboo: 0.3, mulberry: 0.33, pond: 0.38, wood: 0.46, town: 0.3 }
  return focus[id.value] ?? 0.5
}
const portraitSite = computed(() => (width.value < height.value ? focusPoint() * 100 + 0.4 + '%' : undefined))
function focusOffset() {
  return width.value >= height.value ? 0 : (0.5 - focusPoint()) * w.value
}
function focusOffsetY() {
  return id.value === 'world' || regions.includes(id.value) || yardScenes.includes(id.value) || id.value === 'river'
    ? Math.max(0, h.value - height.value) * 0.18
    : 0
}
function initialZoom() {
  if (!yardScenes.includes(id.value) || width.value >= height.value) return 1
  // 竖屏给头像和底栏留出空间，首屏对准工位，仍可以横向拖动查看另一侧。
  const fitHeight = 1 - Math.min(196 / height.value, 0.25)
  return Math.min(fitHeight, (width.value * 3) / baseWidth.value)
}
function reset() {
  z.value = initialZoom()
  x.value = focusOffset()
  y.value = focusOffsetY()
  clamp()
}
function local(e) {
  const rect = viewport.value.getBoundingClientRect()
  return [e.clientX - rect.left - rect.width / 2, e.clientY - rect.top - rect.height / 2]
}
function zoom(f, e) {
  const [a, b] = e ? local(e) : [0, 0],
    old = z.value
  z.value = Math.min(2.6, Math.max(minZoom.value, old * f))
  x.value = a + ((x.value - a) * z.value) / old
  y.value = b + ((y.value - b) * z.value) / old
  clamp()
}
function reveal(a, b, e) {
  if (!e.target.matches(':focus-visible')) return
  x.value = (0.5 - a / 100) * w.value
  y.value = (0.5 - b / 100) * h.value
  clamp()
}
const fingers = new Map()
let dragged = false
function down(e) {
  dragged = fingers.size > 0
  if (e.button === 0) fingers.set(e.pointerId, local(e))
}
function up(e) {
  if (quiet.value && e.type === 'pointerup' && fingers.size === 1 && fingers.has(e.pointerId) && !dragged) quiet.value = false
  fingers.delete(e.pointerId)
}
function move(e) {
  const prev = fingers.get(e.pointerId)
  if (!prev) return
  const el = viewport.value,
    now = local(e)
  const dist = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1])
  if (!el.hasPointerCapture(e.pointerId) && dist(prev, now) < 8) return
  dragged = true
  hover.value = ''
  el.setPointerCapture(e.pointerId)
  const other = [...fingers.entries()].find(([k]) => k !== e.pointerId)?.[1]
  if (other)
    zoom(dist(now, other) / Math.max(1, dist(prev, other)), {
      clientX: (e.clientX + el.getBoundingClientRect().left + width.value / 2 + other[0]) / 2,
      clientY: (e.clientY + el.getBoundingClientRect().top + height.value / 2 + other[1]) / 2,
    })
  else {
    x.value += now[0] - prev[0]
    y.value += now[1] - prev[1]
    clamp()
  }
  fingers.set(e.pointerId, now)
}
function save() {
  return { id: id.value, x: x.value, y: y.value, z: z.value }
}
function load(s) {
  menu.value = ''
  hover.value = ''
  sites.value = false
  emit('hide-order')
  id.value = s.id
  z.value = Math.max(minZoom.value, s.z ?? initialZoom())
  x.value = s.x ?? focusOffset()
  y.value = s.y ?? focusOffsetY()
  clamp()
  list.value = showBuff.value = false
  emit('close')
}
function home() {
  history.value = []
  load({ id: 'home' })
}
function resume() {
  if (!props.activity && !props.battle) return choose('VILLAGE')
  history.value = []
  load({ id: start() })
  emit('resume')
}
function openYard() {
  sites.value = false
  emit('visit', 'YARD')
}
defineExpose({ choose, settingsHost })
function choose(to) {
  menu.value = ''
  sites.value = to === 'siteList'
  if (sites.value) {
    siteFilter.value = 'allSites'
    nextTick(() => siteClose.value?.focus({ preventScroll: true }))
    list.value = false
    return
  }
  if (to.startsWith('site:')) {
    list.value = showBuff.value = false
    return emit('visit', to)
  }
  if (to === 'YARD') return openYard()
  list.value = false
  const building = figures.value && mapSite(to, props.buildings)
  if (building) {
    return emit('visit', 'site:' + building.code)
  }
  if (yardScenes.includes(to) && yardScenes.includes(id.value)) {
    list.value = false
    if (to === id.value) return
    if (history.value.at(-1)?.id === to) return back()
  }
  const destination = sceneForTarget(to.replace(/^work:/, ''))
  if (sceneTile(to.replace(/^work:/, '')) && destination !== id.value) {
    history.value.push(save())
    load({ id: destination })
  }
  list.value = showBuff.value = false
  if (maps.includes(to) || yardScenes.includes(to) || ['wood', 'pond', 'mulberry', 'bamboo'].includes(to)) {
    history.value.push(save())
    load({
      id: to,
    })
  } else emit('visit', to.replace(/^work:/, ''))
}
function back() {
  if (quiet.value) {
    quiet.value = false
    return
  }
  if (menu.value === 'settings') return switchMenu('more')
  if (menu.value || sites.value) return closeOverlay()
  if (showBuff.value || list.value) {
    showBuff.value = list.value = false
    return
  }
  if (props.orderMode) return emit('hide-order')
  if (props.open) return emit('close')
  if (history.value.length) load(history.value.pop())
}
function toggleMap() {
  menu.value = ''
  if (mapMode.value && !props.open && history.value.length) {
    while (history.value.length && mapMode.value) {
      load(history.value.pop())
      if (id.value === 'world' && !history.value.length) break
    }
  } else if (id.value === 'world') emit('close')
  else choose('world')
}
function escape(e) {
  if (!profileOpen.value && e.key === 'Escape' && !e.defaultPrevented && document.activeElement === document.body) back()
}
let observer
onMounted(() => {
  clock = setInterval(() => {
    now.value = new Date()
  }, 60000)
  observer = new ResizeObserver(([{ contentRect: r }]) => {
    if (r.width) {
      const reframe = width.value < height.value !== r.width < r.height || !width.value
      width.value = r.width
      height.value = r.height
      if (reframe) reset()
      else z.value = Math.max(minZoom.value, z.value)
      clamp()
    }
  })
  observer.observe(root.value)
  window.addEventListener('keydown', escape)
})
watch(
  () => props.action,
  (action, previous) => {
    if (!action || action.code === previous?.code) return
    const following = previous && id.value === locate(previous, props.jobs)
    if (props.open || props.orderMode === 'progress' || (!props.orderMode && following)) {
      history.value = []
      id.value = start()
      reset()
    }
  },
)
watch([hasTerrain, id, () => props.open], () => {
  hover.value = ''
})
watch(workingScene, (working) => {
  if (working) reset()
})
watch(id, async () => {
  await nextTick()
  if (!canvas.value || matchMedia('(prefers-reduced-motion: reduce)').matches) return
  gsap.fromTo(canvas.value, { scale: mapMode.value ? 0.8 : 1.06 }, { scale: 1, duration: 0.68, overwrite: true })
  gsap.fromTo(mist.value, { opacity: 1 }, { opacity: 0, duration: 0.8, overwrite: true })
})
onBeforeUnmount(() => {
  clearInterval(clock)
  observer.disconnect()
  window.removeEventListener('keydown', escape)
  gsap.killTweensOf([canvas.value, mist.value])
})
</script>
<style scoped src="./sceneAtlas.css"></style>
<style scoped src="./journey.css"></style>
<style scoped src="./inkAtlas.css"></style>
