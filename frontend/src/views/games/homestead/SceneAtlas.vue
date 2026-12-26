<template>
  <div
    ref="root"
    tabindex="-1"
    class="atlas"
    :data-lettering="settings.lettering"
    :class="{ quiet, han: locale.startsWith('zh') }"
    @keydown.esc.stop="!$event.defaultPrevented && back()"
  >
    <div
      :inert="open || !!panelName || !!play"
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
      <img v-if="art && (z < 1 || (training && (h < height || w < width)))" class="ink-backdrop" alt="" :src="art" />
      <div ref="panSurface" class="pan-surface" :class="{ 'yard-portrait': width < height && z < 1 }">
        <PracticeGround
          v-if="room?.practice && building"
          :key="building.code"
          :row="building"
          :skills="skills"
          :vitals="vitals"
          :quiet="quiet"
          @manage="choose('site:' + building.code)"
          @visit="choose"
        />
        <div v-else class="land" :style="geometry">
          <img :key="id" :src="art" :style="crop" alt="" draggable="false" />
          <TerrainArt v-if="raisedEdge" :art="art" :crop="crop" :world="id === 'world'" :edge="raisedEdge" />
          <div
            :style="{ left: portraitSite }"
            class="scene-site"
            v-if="!play && site && !floor.length && (site.level || site.phase || decor?.level || decor?.phase)"
            :key="site.code + site.level"
          >
            <YardLandmark v-if="site.level || site.phase" :code="site.code" :level="site.level" :max-level="site.maxLevel" />
            <YardLandmark v-if="decor?.level" class="site-decor" :code="decor.code" :level="decor.level" :max-level="1" />
            <span v-if="site.phase || decor?.phase" class="scaffolding" aria-hidden="true"></span>
            <YardActivity :phase="site.phase || decor?.phase" />
          </div>
          <PaintedActor v-if="id === 'home' && !open && !action && !activity && !battle" skill="greeting" class="yard-guest" />
          <PaintedActor
            v-if="!play && !browsing && workingScene && !open"
            class="field-worker"
            :skill="action.skill"
            :paused="activity?.paused"
          />
          <div v-if="!play && immersed && !orderMode && !activity?.paused" class="ambient" :class="id" aria-hidden="true">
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
              @click="enterPoint(to || key)"
            />
          </svg>
          <template v-if="training">
            <MapFigure
              v-for="[a, b, key, to] of entries"
              :key="id + key"
              class="place-art"
              :class="{ training, portrait: portraitTown }"
              :style="{
                left: a + '%',
                top: b + '%',
                width: (portraitTown ? portraitPlots : trainingPlots)[key][2] + '%',
              }"
              :code="key"
              @pointerenter="pointAt(key, $event)"
              @pointerleave="hover = ''"
              :level="mapSite(to || key, buildings)?.level"
              :phase="mapSite(to || key, buildings)?.phase"
              :lit="hover === key"
              @click="!quiet && enterPoint(to || key)"
            />
          </template>
          <div class="light" :class="[sky.light, sky.season, { indoor }]" aria-hidden="true"></div>
          <WorkshopFloor
            v-if="floor.length && showStops"
            :key="id"
            :skill="floorSkill"
            :row="site"
            :decor="decor"
            :scale="w"
            :portrait="width < w * 0.78"
            v-bind="{ activity, inventory, recipes, itemName, skills }"
            @focus="panTo"
            @visit="enterPoint"
          />
          <button
            v-show="showStops"
            v-for="[a, b, key, to] of play || floor.length ? [] : entries"
            :key="key"
            class="pin"
            @pointerenter="pointAt(key, $event)"
            @pointerleave="hover = ''"
            @blur="hover = ''"
            :class="{
              lifted: (training || raisedEdge) && hover === key,
              training,
              major: id === 'world',
              inscription: !site,
              danger: to?.startsWith('d:') || to?.startsWith('w:'),
            }"
            :style="{ left: a + '%', top: b + '%' }"
            @focus="focusPin(key, a, b, $event)"
            @click="enterPoint(to || key)"
          >
            <small v-if="marker(to || key)" class="marker">{{ marker(to || key) }}</small>
            <span v-if="id === 'world'" class="stamp">{{ regionStamp(key) }}</span>
            <span class="place-text">{{
              to?.startsWith('site:') && site ? t('upgrade') + ' · ' + site.level + '/' + site.maxLevel : t(key)
            }}</span
            ><span v-if="training && mapSite(to || key, buildings)" class="rank-mark">
              {{ mapSite(to || key, buildings).level
              }}<template v-if="mapSite(to || key, buildings).phase"> · {{ t('construction') }}</template></span
            ><small v-else-if="district && mapSite(to || key, buildings)?.phase" class="marker">{{ t('construction') }}</small
            ><small v-if="levels[key]" :class="locks[key] ? 'gate' : 'region-level'">{{ levelLabel(key) }}</small>
          </button>
        </div>
      </div>
      <div
        v-if="!indoor && (sky.weather !== 'clear' || sky.season === 'autumn' || sky.season === 'spring')"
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
      <button
        v-for="spot in directions"
        :key="spot.key"
        class="look"
        :class="spot.side"
        :aria-label="t('lookAround', { place: t(spot.key) })"
        @click="panTo(spot.x, spot.y)"
      >
        {{ spot.side === 'west' ? '‹ ' : '' }}{{ t(spot.key) }}{{ spot.side === 'east' ? ' ›' : '' }}
      </button>
    </div>
    <slot v-if="play" name="hands" :site="play" :active="!open && !panelName && !quiet" :leave="leaveGame" :room="lookAround" />
    <button v-if="quiet" class="restore" @click="quiet = false">‹ {{ t('exitScene') }}</button>
    <template v-else>
      <div v-if="!open && !menu && !play" class="top" :inert="!!panelName">
        <div class="identity">
          <div class="status">
            <button class="portrait" :aria-label="t('profile')" @click="profileOpen = true">
              <InkPortrait />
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
          <StatusShortcuts :projects="projects" :buffs="buffs" @site="choose('site:' + $event)" />
          <TransitionGroup tag="div" name="loot" class="loot" aria-live="polite" aria-relevant="additions text">
            <div v-for="g in gains" :key="g.id" class="loot-item">
              <MaterialIcon :code="g.money ? 'COIN' : g.code" />
              <span class="loot-name">{{ g.name }}</span>
              <b>+{{ g.qty }}</b>
            </div>
          </TransitionGroup>
        </div>
        <div class="tools">
          <button v-if="history.length" @click="back">‹ {{ t('back') }}</button
          ><button @click="toggleMap">{{ mapMode && history.length ? t('close') : t('map') }}</button>
        </div>
      </div>
      <div v-if="open || panelName" class="journal-mask" aria-hidden="true" @click="closeOverlay"></div>
      <template v-if="!open">
        <div v-if="!orderMode && !play" class="controls" v-show="!menu && !list">
          <button @click="list = !list">{{ t('list') }}</button
          ><template v-if="!room?.practice"
            ><button :aria-label="t('plus')" @click="zoom(1.25)">＋</button><button @click="reset">{{ t('reset') }}</button
            ><button :aria-label="t('minus')" @click="zoom(0.8)">－</button></template
          >
        </div>
        <div v-if="list" class="choices place-list">
          <div class="panel-heading">
            <strong>{{ t('list') }}</strong
            ><button type="button" data-panel-close :aria-label="t('close')" @click="closeOverlay">×</button>
          </div>
          <button v-for="[, , key, to] in entries" :key="key" @click="enterPoint(to || key)">
            {{ floor.length ? (to === 'BAG' ? t('BAG') : floorLabel(key)) : placeName(key)
            }}<small v-if="levels[key]">{{ levelLabel(key) }}</small
            ><small v-if="marker(to || key)">{{ marker(to || key) }}</small>
          </button>
        </div>
        <div v-if="yardScenes.includes(id) && !orderMode && !immersed && !menu && !list" class="title yard-switch">
          <button v-for="room in yardScenes" :key="room" type="button" :aria-pressed="room === id" @click="choose(room)">
            {{ t(room === 'home' ? 'courtyard' : room) }}
          </button>
        </div>
        <PlaceLedger
          v-else-if="room && !room.practice && showStops"
          :key="id"
          v-bind="{
            room,
            building,
            routes,
            route,
            bazaarMarkets,
            regionRows,
            activeTrip,
            tripRemaining,
            inventory,
            itemName,
            questSlotRows,
            activity,
          }"
          @tier="selectedTier = $event"
          @visit="emit('visit', $event)"
          @go="choose"
          @resume="resume"
        />
        <strong v-else-if="showStops && !yardScenes.includes(id)" class="title"
          >— {{ placeName(room?.title || tile?.title || id) }} —</strong
        >
      </template>
      <slot v-if="!play && !menu && !list" :scene="id" :on-site="immersed" />
      <nav :class="{ playing: play && !open && !panelName }">
        <button
          :class="{ 'is-current': open && pane === key }"
          v-for="key in dock"
          :key="key"
          @click="key === 'yard' ? home() : choose(key)"
        >
          <img :src="yardPageArt[key.toUpperCase()]" alt="" />{{ t(key) }}
        </button>
        <button type="button" class="extras" :aria-expanded="!!menu" @click="toggleMenu">
          <span aria-hidden="true" class="extra-grid"></span>{{ t('more') }}
        </button>
      </nav>
      <aside v-if="menu" class="extras-pane">
        <div class="panel-heading">
          <button v-if="menu === 'settings'" ref="backButton" @click="back">‹ {{ t('more') }}</button>
          <strong>{{ t(menu) }}</strong>
          <button data-panel-close :aria-label="t('close')" @click="closeOverlay">×</button>
        </div>
        <template v-if="menu === 'more'">
          <div class="shortcuts">
            <button v-for="key in ['CODEX', 'HONORS', 'YARD', 'RIVER', 'SHOP', 'EXPLORE', 'DUNGEON']" :key="key" @click="choose(key)">
              {{ t(key) }}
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
import PracticeGround from './PracticeGround.vue'
import PlaceLedger from './PlaceLedger.vue'
import WorkshopFloor from './WorkshopFloor.vue'
import { workshopMessages, workshopStops } from './workshopFloor'
import { districts } from './districtScenes'
import { localRoom, roomFor, roomStops, harvestRoutes } from './placeRooms'
import { computed, ref, onMounted, onBeforeUnmount, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import portraitPeak from '../../../assets/games/homestead/landscape/peaks-portrait.webp'
import peaks from '../../../assets/games/homestead/landscape/peaks.webp'
import { trainingPlots, portraitPlots } from './trainingPeak'
import { playableSite, remainingRuns } from './sceneWork'
import TerrainArt from './TerrainArt.vue'
import InkPortrait from './InkPortrait.vue'
import MapFigure from './MapFigure.vue'
import { terrainEdge, mapSite } from './villages'
import { climateAt, gateFor, routePin, workLocation } from './atlasJourney'
import { yardPageArt } from './yardPageArt'
import { vitalBars } from './currentWorkBattle'
import { gsap } from 'gsap'
import { atlasMessages } from './atlasMessages'
import StatusShortcuts from './StatusShortcuts.vue'
import AtlasProfile from './AtlasProfile.vue'
import MaterialIcon from './MaterialIcon.vue'
import PaintedActor from './PaintedActor.vue'
import { ElMessage } from '@/utils/overlayFeedback'
import { workshopScene, siteSkill, siteInterior, projectUpdates } from './siteGrowth'
import YardActivity from './YardActivity.vue'
import YardLandmark from './YardLandmark.vue'
import {
  sceneForTarget,
  sceneTile,
  points,
  regions,
  maps,
  yardScenes,
  locate,
  jobTier,
  encounterTier,
  areaOf,
  workshops,
} from './sceneAtlas'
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
  inventory: { type: Object, default: () => ({}) },
  recipes: { type: Array, default: () => [] },
  itemName: Function,
  bazaarMarkets: Array,
  regionRows: Array,
  activeTrip: Object,
  tripRemaining: String,
  questSlotRows: Array,
  buildings: { type: Array, default: () => [] },
})
const emit = defineEmits(['visit', 'close', 'resume', 'hide-order', 'queue', 'repeat'])
const { t, locale } = useI18n({ useScope: 'local', messages: atlasMessages })
const floorLabel = (key) => (workshopMessages[locale.value] || workshopMessages.en)[key]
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
  list = ref(false)
const district = computed(() => Object.hasOwn(districts, id.value))
const room = computed(() => localRoom(id.value))
const building = computed(() => room.value?.code && props.buildings.find((r) => r.code === room.value.code))
const selectedTier = ref(0)
const routes = computed(() =>
  room.value?.site && building.value?.skill ? harvestRoutes(building.value.skill, props.jobs, props.skills, props.inventory) : [],
)
const route = computed(
  () => routes.value.find((r) => r.tier === selectedTier.value) || routes.value.findLast((r) => !r.locked) || routes.value[0],
)
const site = computed(() => {
  const skill = siteSkill(id.value)
  return skill && props.buildings?.find((row) => row.group === 'YARD' && row.skill === skill)
})
const decor = computed(() => {
  const skill = site.value?.skill || building.value?.skill
  return skill ? props.buildings.find((r) => r.group === 'DECOR' && r.skill === skill) : undefined
})
const floorSkill = computed(() => (id.value === 'wood' ? 'CRAFT' : id.value))
const floor = computed(() => workshopStops(floorSkill.value, site.value, decor.value))
const indoor = computed(() => id.value === 'chamber' || room.value?.indoor || !!floor.value.length)
const play = ref(null)
const browsing = ref(false)
const showStops = computed(
  () => !play.value && !props.open && !quiet.value && !menu.value && !list.value && !props.orderMode && !immersed.value,
)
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
  if (destination.startsWith('site:')) destination = 'place:' + destination.slice(5)
  destination = sceneForTarget(destination)
  const working =
    (workplace.value && routePin(id.value, workplace.value) === destination) ||
    (battleTier.value && destination === 'd:' + props.battle.region.replace(/_DEEP$/, ''))
  if (working) return routePin(id.value, origin.value) === destination ? t('journey') + ' · ' + t('atWork') : t('atWork')
  if (routePin(id.value, origin.value) === destination) return t('journey')
  return ''
}
function closeOverlay() {
  list.value = false
  if (props.orderMode) emit('hide-order')
  menu.value = ''
  if (props.open) emit('close')
}
function menuAction(action) {
  menu.value = ''
  emit(action)
}
function toggleMenu() {
  if (props.open) emit('close')
  if (props.orderMode) emit('hide-order')
  list.value = false
  menu.value = menu.value ? '' : 'more'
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
const locks = computed(() =>
  mapMode.value ? Object.fromEntries(entries.value.map((row) => [row[2], gateFor(row[2], props.jobs, props.skills)])) : {},
)
const entries = computed(() => {
  if (floor.value.length) return floor.value.map((p) => [p.x, p.y, p.label, p.target])
  if (room.value && id.value !== 'school') return roomStops(room.value, route.value, decor.value)
  const group = points(id.value)
  if (portraitTown.value)
    return group.map(([, , key, to]) => {
      const [x, y] = portraitPlots[key]
      return [x, y, key, to]
    })
  if (!site.value) return group
  const rest = group.filter((p) => !p[3]?.startsWith('site:'))
  if (width.value < height.value) {
    if (project.value?.code === site.value.code) return rest
    return [...rest, [focusPoint() * 100, 40, 'upgrade', 'site:' + site.value.code]]
  }
  return rest.length === group.length ? [...rest, [76, 62, 'upgrade', 'site:' + site.value.code]] : group
})
const immersed = computed(
  () =>
    !browsing.value && !!props.action && props.fieldWork && !props.action.battle && !props.orderMode && id.value === start() && !list.value,
)
const mapMode = computed(() => maps.includes(id.value))
const hasTerrain = computed(
  () =>
    !play.value &&
    (mapMode.value || room.value || yardScenes.includes(id.value)) &&
    !training.value &&
    !room.value?.practice &&
    !props.orderMode &&
    !quiet.value &&
    !menu.value &&
    !list.value &&
    !immersed.value,
)
const outlines = computed(() =>
  hasTerrain.value ? Object.fromEntries(entries.value.map(([a, b, key]) => [key, terrainEdge(id.value, key, a, b)])) : {},
)
const raisedEdge = computed(() => outlines.value[hover.value] || '')
const projects = computed(() => props.buildings.filter((row) => row.phase))
const workingScene = computed(() => props.fieldWork && !!props.action && id.value === start())
const tile = computed(() => {
  if (id.value === 'waters') return { sheet: 'villages', index: 8, title: id.value }
  if (room.value?.tile) return room.value.tile
  if (!play.value && workingScene.value && id.value === 'mulberry') return sceneTile('z:WOOD:1')
  if ((play.value || workingScene.value) && id.value === 'pond') return sceneTile('z:FISHING:1')
  if (site.value && (id.value !== 'wood' || workingScene.value || site.value.level >= 5)) {
    const interior = siteInterior(site.value.skill, site.value.level)
    if (interior) return interior
  }
  return sceneTile(id.value)
})
const workshop = computed(() =>
  id.value === 'SALVAGE' ? images['../../../assets/games/homestead/atlas/salvage.webp'] : workshopScene(site.value),
)
const crop = computed(() => {
  if (training.value || workshop.value) return {}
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
const sceneArt = import.meta.glob('../../../assets/games/homestead/atlas/scenery/*.webp', { eager: true, import: 'default' })
const art = computed(() => {
  if (workshop.value) return workshop.value
  if (training.value) return portraitTown.value ? portraitPeak : peaks
  const picture = sceneArt['../../../assets/games/homestead/atlas/scenery/' + (room.value?.art || id.value) + '.webp']
  if (picture) return picture
  let key = id.value === 'bamboo' ? 'hunt' : id.value

  if (tile.value) key = tile.value.sheet === 'villages' ? 'villages' : 'set-' + tile.value.sheet
  return images['../../../assets/games/homestead/atlas/' + key + '.webp']
})
const root = ref(),
  viewport = ref(),
  panSurface = ref(),
  mist = ref()
const width = ref(0),
  height = ref(0),
  x = ref(0),
  y = ref(0),
  z = ref(1)
const portraitTown = computed(() => training.value && width.value < height.value)
const baseWidth = computed(() => Math.max(width.value, (height.value * 16) / 9))
const minZoom = computed(() =>
  ((mapMode.value && !training.value) || yardScenes.includes(id.value) || room.value) && baseWidth.value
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
// 保留原画比例。竖屏一次只提示左右各一处最近的画外地点，移过去后仍需玩家点选。
const directions = computed(() => {
  if (!showStops.value || room.value?.practice || !(district.value || room.value) || width.value >= height.value || w.value <= width.value)
    return []
  const nearest = {}
  for (const [a, b, key] of entries.value) {
    const dx = (a / 100 - 0.5) * w.value + x.value
    const distance = Math.abs(dx)
    if (distance < width.value / 2 - 16) continue
    const side = dx < 0 ? 'west' : 'east'
    if (!nearest[side] || nearest[side].distance > distance) nearest[side] = { side, distance, x: a, y: b, key }
  }
  return Object.values(nearest)
})
function clamp() {
  const limit = (v, d) => (d <= 0 ? 0 : Math.min(d, Math.max(-d, v)))
  x.value = limit(x.value, (w.value - width.value) / 2)
  y.value = limit(y.value, (h.value - height.value) / 2)
}
function focusPoint() {
  // 桑树坡左侧是梯子和竹篮，竖屏把树根留在右侧的草坡。
  if (play.value && id.value === 'mulberry') return 0.81
  if (play.value?.skill === 'FISHING') return 0.36
  if (workingScene.value) return 0.5
  if (floor.value.length) return floor.value[0].x / 100
  if (room.value) return entries.value[0][0] / 100
  const focus = { home: 0.45, chamber: 0.75, outskirts: 0.24, bamboo: 0.3, mulberry: 0.33, pond: 0.38, wood: 0.46, town: 0.3 }
  return focus[id.value] ?? 0.5
}
const portraitSite = computed(() => (width.value < height.value ? focusPoint() * 100 + 0.4 + '%' : undefined))
function focusOffset() {
  if (width.value >= height.value && !(floor.value.length && width.value < w.value * 0.78)) return 0
  return (0.5 - focusPoint()) * w.value
}
function focusOffsetY() {
  return id.value === 'world' || regions.includes(id.value) || yardScenes.includes(id.value) || id.value === 'river'
    ? Math.max(0, h.value - height.value) * 0.18
    : 0
}
function initialZoom() {
  if (room.value?.practice) return 1
  if (!(yardScenes.includes(id.value) || district.value || room.value) || width.value >= height.value) return 1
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
  panTo(a, b)
}
function panTo(a, b) {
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
  return { id: id.value, x: x.value, y: y.value, z: z.value, tier: selectedTier.value }
}
function load(s) {
  browsing.value = false
  play.value = s.play || null
  menu.value = ''
  hover.value = ''
  emit('hide-order')
  id.value = s.id
  selectedTier.value = s.tier || 0
  z.value = Math.max(minZoom.value, s.z ?? initialZoom())
  x.value = s.x ?? focusOffset()
  y.value = s.y ?? focusOffsetY()
  clamp()
  list.value = false
  emit('close')
}
function home() {
  history.value = []
  load({ id: 'home' })
}
function lookAround() {
  browsing.value = true
  play.value = null
  reset()
}
function leaveGame() {
  if (history.value.length) back()
  else lookAround()
}
function resume() {
  if (!props.activity && !props.battle) return choose('VILLAGE')
  history.value = []
  load({ id: start() })
  emit('resume')
}
const panelName = computed(() => {
  if (props.open || quiet.value) return ''
  if (menu.value) return menu.value
  if (list.value) return 'list'
  return props.orderMode || ''
})
defineExpose({ choose, settingsHost, panelName })
function enterPoint(to) {
  if (floor.value.length) {
    list.value = false
    if (playableSite(to)) return choose(to)
    return emit('visit', to)
  }
  // 同一建筑在村图上是入口，在场内、施工快览里直接管营建。
  if ((training.value || district.value) && to.startsWith('site:')) return choose('place:' + to.slice(5))
  if (room.value && id.value === to) {
    list.value = false
    return emit('visit', to)
  }
  choose(to)
}
function choose(to, repeatCode = '') {
  menu.value = ''
  if (to.startsWith('site:')) {
    list.value = false
    return emit('visit', to)
  }
  list.value = false
  if (to.startsWith('place:')) {
    const row = props.buildings.find((r) => r.code === to.slice(6))
    const target = roomFor(row)
    if (!target) return emit('visit', 'site:' + to.slice(6))
    to = target
  }
  const game = playableSite(to)
  if (game) {
    if (repeatCode) game.recipe = repeatCode
    if (id.value !== game.id) history.value.push(save())
    return load({ id: game.id, play: game })
  }
  if (localRoom(to) || Object.hasOwn(workshops, to)) {
    const destination = sceneForTarget(to)
    if (id.value !== destination) history.value.push(save())
    return load({ id: destination })
  }
  if ((yardScenes.includes(to) && yardScenes.includes(id.value)) || (district.value && maps.includes(to))) {
    list.value = false
    if (to === id.value) return
    if (history.value.at(-1)?.id === to) return back()
  }
  const destination = sceneForTarget(to.replace(/^work:/, ''))
  if (sceneTile(to.replace(/^work:/, '')) && destination !== id.value) {
    history.value.push(save())
    load({ id: destination })
  }
  list.value = false
  if (maps.includes(to) || yardScenes.includes(to) || ['pond', 'mulberry', 'bamboo'].includes(to)) {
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
  if (menu.value || list.value) return closeOverlay()
  if (props.orderMode) return emit('hide-order')
  if (props.open) return emit('close')
  if (history.value.length) load(history.value.pop())
  else if (play.value) lookAround()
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
    // 在眼前场地开工时保留来路，收起工作单后仍可退回原街巷。
    if (id.value === start() || play.value || browsing.value) return
    if ((props.open && props.pane === 'WORK') || props.orderMode === 'progress' || (!props.orderMode && following)) {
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
  if (working && !play.value) reset()
})
watch(id, async () => {
  await nextTick()
  if (!panSurface.value || matchMedia('(prefers-reduced-motion: reduce)').matches) return
  gsap.fromTo(panSurface.value, { scale: mapMode.value ? 0.8 : 1.06 }, { scale: 1, duration: 0.68, overwrite: true })
  gsap.fromTo(mist.value, { opacity: 1 }, { opacity: 0, duration: 0.8, overwrite: true })
})
onBeforeUnmount(() => {
  clearInterval(clock)
  observer.disconnect()
  window.removeEventListener('keydown', escape)
  gsap.killTweensOf([panSurface.value, mist.value])
})
</script>
<style scoped src="./sceneAtlas.css"></style>
<style scoped src="./journey.css"></style>
<style scoped src="./inkAtlas.css"></style>
