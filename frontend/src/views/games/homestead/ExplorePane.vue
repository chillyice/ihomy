<template>
  <header class="hs-now trip-status" :class="{ 'is-trip': activeTrip }">
    <div class="hs-now-top">
      <PlaceArt v-if="activeTrip" class="trip-art" :code="activeTrip.region" :size="34" />
      <span v-else class="hs-now-icon" aria-hidden="true">🧭</span>
      <div class="hs-now-text">
        <b class="hs-now-title">{{
          activeTrip ? $t('games.homestead.explore.onTrip', { name: activeRegionName }) : $t('games.homestead.explore.title')
        }}</b>
        <span class="hs-now-sub">
          <strong>{{ $t('games.homestead.gear.powerShort', { n: power }) }}</strong>
          <template v-if="expedition.combatLevel != null">
            · {{ $t('games.homestead.professions.combatLevel', { n: expedition.combatLevel }) }}</template
          >
        </span>
      </div>
      <button
        type="button"
        class="hs-exp-points hs-token"
        data-hs-item="EXPLORE_POINTS"
        :disabled="busy"
        :aria-label="$t('games.homestead.explore.toShop')"
        @click="$emit('gotoShop')"
      >
        {{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }} · {{ $t('games.homestead.explore.exchange') }} ↗
      </button>
    </div>
    <div class="trip-line">
      <span class="hs-now-sub">
        {{ $t('games.homestead.explore.quota', { used: expedition.used, limit: expedition.limit }) }} ·
        {{ $t('games.homestead.explore.resetIn', { time: expResetText }) }}
      </span>
      <span v-if="activeTrip" class="trip-time">{{ $t('games.homestead.explore.returnIn', { time: tripRemaining }) }}</span>
    </div>
    <WorkProgress v-if="tripTimer" class="trip-progress" :timer="tripTimer" :label="activeRegionName" />
  </header>

  <nav class="trail-switch">
    <button
      v-for="key in ['regions', 'history']"
      :key="key"
      :aria-pressed="tab === key"
      class="hs-filter-chip"
      :class="{ 'is-on': tab === key }"
      @click="tab = key"
    >
      {{ $t('games.homestead.explore.' + key) }} · {{ key === 'regions' ? regionRows.length : tripHistory.length }}
    </button>
  </nav>
  <div v-show="tab === 'regions'" class="hs-region-grid">
    <button v-for="row in regionRows" :key="row.code" type="button" class="hs-region" aria-haspopup="dialog" @click="choose(row)">
      <span aria-hidden="true" class="route-picture" :style="routeArt(row.code)"></span
      ><span class="hs-region-head">
        <b><PlaceArt :code="row.code" :size="26" />{{ row.name }}</b>
        <span>{{ $t('games.homestead.explore.minutes', { n: row.minutes }) }}</span>
      </span>
      <span class="region-needs">
        <span :class="{ 'is-short': !row.levelOk }">{{
          $t('games.homestead.explore.requireLine', { skill: row.skillName, n: row.requireLevel })
        }}</span>
        <span :class="{ 'is-short': !row.powerOk }">{{ $t('games.homestead.gear.powerShort', { n: row.powerFloor }) }}</span>
      </span>
    </button>
  </div>

  <ActionDialog v-if="trip" v-model="open" :title="trip.name" sheet>
    <template #header>
      <div class="trip-title">
        <PlaceArt :code="trip.code" :size="34" />
        <b>{{ trip.name }}</b>
        <span>{{ $t('games.homestead.explore.minutes', { n: trip.minutes }) }}</span>
      </div>
    </template>
    <div class="trip">
      <div class="trip-gates">
        <button type="button" :class="{ 'is-short': !trip.levelOk }" @click="visit({ code: trip.skill })">
          {{ $t('games.homestead.explore.skillCheck', { skill: trip.skillName, current: trip.level, n: trip.requireLevel }) }} ↗
        </button>
        <button type="button" :class="{ 'is-short': !trip.powerOk }" @click="visit({ code: 'GEAR' })">
          {{ $t('games.homestead.explore.powerCheck', { current: power, n: trip.powerFloor }) }} ↗
        </button>
      </div>
      <CraftCosts
        :coins="trip.feeCoins"
        :wallet="coins"
        :materials="trip.supplies"
        :inventory="inventory"
        :item-name="itemName"
        @inspect="$emit('supply', $event, origin())"
      />
      <label v-if="trip.fieldSupplies.length" class="trip-kit">
        {{ $t('games.homestead.explore.fieldKit') }}
        <select :value="selectedKit" :disabled="busy" @change="kits[trip.code] = $event.target.value">
          <option value="">{{ $t('games.homestead.explore.noFieldKit') }}</option>
          <option v-for="kit in trip.fieldSupplies" :key="kit.item" :value="kit.item">
            {{ $t('games.homestead.explore.fieldChoice', { name: kit.name, qty: kit.qty, event: kit.event, n: kit.score }) }}
          </option>
        </select>
      </label>
      <div class="trip-odds">
        <b>{{ $t('games.homestead.explore.expectScore', { n: trip.expectScore }) }}</b>
        <span v-if="trip.patternPpm">{{ $t('games.homestead.explore.gearHint', { n: trip.patternPpm / 10000 }) }}</span>
      </div>
      <div class="hs-region-events">
        <span v-for="ev in trip.events" :key="ev.key" class="hs-ev">{{ ev.label }} {{ ev.difficulty }}</span>
      </div>
      <div v-if="scout" class="trip-scout">
        <button type="button" class="hs-mini" @click="visit({ type: 'wild', map: scout.id })">
          {{ $t('games.homestead.wildLink.scout', { region: pickName(scout, locale), n: expedition?.scouts?.[scout.id] || 0 }) }} ↗
        </button>
        <span>{{ $t('games.homestead.wildLink.note') }}</span>
      </div>
    </div>
    <template #footer>
      <div class="action-buttons">
        <button
          v-if="trip.missingSupply"
          type="button"
          class="hs-mini is-main"
          :disabled="busy"
          :data-hs-item="trip.missingSupply"
          @click="$emit('supply', trip.missingSupply, origin())"
        >
          {{ $t('games.homestead.explore.prepare', { name: itemName(trip.missingSupply) }) }} ↗
        </button>
        <button v-else type="button" class="hs-mini is-main" :disabled="busy || !trip.ok" @click="depart">
          {{ trip.reason || $t('games.homestead.explore.dispatch') }}
        </button>
      </div>
    </template>
  </ActionDialog>

  <section v-if="tab === 'history'">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.explore.history') }}</span>
    </h2>
    <p v-if="!tripHistory.length" class="hs-empty">{{ $t('games.homestead.explore.historyEmpty') }}</p>
    <div v-else class="hs-history">
      <button v-for="row in tripHistory" :key="row.id" type="button" class="hs-history-row" @click="openReport(row.report)">
        <span class="hs-history-name">{{ row.name }}</span>
        <span class="hs-history-meta">
          {{ $t('games.homestead.explore.historyPassed', { p: row.passed, n: row.total }) }} ·
          {{ $t('games.homestead.explore.reportPointGain', { n: row.points }) }}
        </span>
      </button>
    </div>
  </section>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead'
import PlaceArt from './PlaceArt.vue'
import WorkProgress from './WorkProgress.vue'

import ActionDialog from './ActionDialog.vue'
import CraftCosts from './CraftCosts.vue'

const emit = defineEmits(['gotoShop', 'supply', 'locate'])
const { locale } = useI18n()
const props = defineProps({
  initialRegion: String,
  initialKit: String,
  coins: Number,
  inventory: Object,
  itemName: Function,
  wildIndex: Array,
  tripTimer: Object,
  tripRemaining: String,
  activeRegionName: null,
  activeTrip: null,
  busy: null,
  compact: null,
  dispatch: null,
  expResetText: null,
  expedition: null,
  openReport: null,
  points: null,
  power: null,
  regionRows: null,
  tripHistory: null,
})
const tab = ref('regions')
const art = import.meta.glob('../../../assets/games/homestead/atlas/*.webp', { eager: true, import: 'default' })
const trails = {
  HILL_PATH: ['WOOD', 0],
  CREEK_VALLEY: ['FISHING', 2],
  PINE_RIDGE: ['WOOD', 2],
  MIST_CLIFF: ['STONE', 5],
  OLD_MINE: ['STONE', 3],
  SNOW_RIDGE: ['FISHING', 7],
  BAMBOO_HOLLOW: ['battle', 0],
  SECRET_REALM: ['FORAGE', 8],
  FROST_CAVE: ['FORAGE', 7],
  SKY_PEAK: ['STONE', 8],
}
function routeArt(code) {
  const [sheet, n] = trails[code] || ['WOOD', 0]
  return {
    backgroundImage: 'url(' + art['../../../assets/games/homestead/atlas/set-' + sheet + '.webp'] + ')',
    backgroundPosition: (n % 3) * 50 + '% ' + Math.floor(n / 3) * 50 + '%',
  }
}
const area = ref(props.initialRegion)
const open = ref(Boolean(area.value))
const kits = reactive(props.initialRegion ? { [props.initialRegion]: props.initialKit || '' } : {})
const trip = computed(() => props.regionRows?.find((row) => row.code === area.value))
const scout = computed(() => props.wildIndex?.find((route) => route.areas.includes(area.value)))
const selectedKit = computed(() => (trip.value?.fieldSupplies.some((kit) => kit.item === kits[area.value]) ? kits[area.value] : ''))
function choose(row) {
  area.value = row.code
  open.value = true
}
function origin() {
  return {
    pane: 'EXPLORE',
    name: trip.value.name,
    focus: { area: area.value, kit: selectedKit.value },
    inputs: trip.value.supplies,
    runs: 1,
  }
}
function visit(target) {
  emit('locate', target, origin())
}
async function depart() {
  const row = trip.value
  if (row?.ok && (await props.dispatch(row, selectedKit.value)) && area.value === row.code) open.value = false
}
</script>

<style scoped>
.trip-status {
  position: relative;
  overflow: hidden;
}
.trip-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  min-height: 18px;
}
.trip-status .hs-now-sub {
  white-space: normal;
  overflow: visible;
}
@media (max-width: 350px) {
  .trip-status .hs-now-icon,
  .trip-status .trip-art {
    display: none;
  }
}
.trip-time {
  flex: none;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--gs-accent);
}
.hs-shell .trip-status .trip-progress {
  position: absolute;
  inset: auto 0 0;
  height: 4px;
  margin: 0;
}
button.hs-exp-points {
  cursor: pointer;
  min-height: 34px;
}
@media (max-width: 680px) {
  .hs-shell button.hs-region {
    padding: 9px 8px 9px 14px;
  }
  .hs-region .hs-region-head,
  .hs-region-head b {
    gap: 4px;
  }
  .hs-region .hs-region-head > span {
    font-size: 11px;
  }
}
.hs-shell button.hs-region {
  min-width: 0;
  gap: 7px;
  cursor: pointer;
  font: inherit;
  color: var(--color-text);
  text-align: left;
}
.hs-shell button.hs-region:hover,
.trip-gates button:hover {
  border-color: var(--gs-accent);
}
.hs-region .hs-region-head,
.hs-region-head b,
.trip-title,
.trip-odds,
.region-needs,
.trip-scout {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.region-needs,
.trip-odds {
  justify-content: space-between;
}
.region-needs,
.hs-region .hs-region-head > span,
.trip-title span,
.trip-odds span,
.trip-scout span {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.trip-title b {
  color: var(--color-text);
  font-size: 17px;
}
.trip,
.trip-kit {
  display: grid;
  gap: 12px;
  color: var(--color-text);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}
.trip-gates {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}
.trip-gates button,
.trip-kit select {
  min-width: 0;
  min-height: 36px;
  font: inherit;
  color: inherit;
  border: 1px solid var(--hs-line);
  background: var(--hs-tone);
  border-radius: 9px;
  cursor: pointer;
  padding: 5px;
}
.trip .is-short {
  color: var(--color-danger);
}
.region-needs span:not(.is-short) {
  color: var(--gs-accent);
}
.trip-kit {
  min-width: 0;
  gap: 5px;
}
.trip-kit select {
  width: 100%;
  background: var(--color-card);
}
.trip-odds {
  padding-top: 10px;
  border-top: 1px solid var(--hs-line);
}
.trip .hs-ev {
  font-size: 12px;
  line-height: 22px;
}
.trip-scout {
  align-items: flex-start;
}
</style>
