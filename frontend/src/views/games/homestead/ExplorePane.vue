<template>
  <header class="hs-now">
    <div class="hs-now-top">
      <span class="hs-now-icon" aria-hidden="true">🧭</span>
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.explore.title') }}</b>
        <span class="hs-now-sub">
          {{ $t('games.homestead.explore.quota', { used: expedition.used, limit: expedition.limit }) }} ·
          {{ $t('games.homestead.explore.resetIn', { time: expResetText }) }}
        </span>
      </div>
      <span class="hs-exp-points">{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</span>
    </div>
    <p v-if="expedition.combatLevel != null" class="hs-now-sub">
      <strong>{{ $t('games.homestead.professions.combatLevel', { n: expedition.combatLevel }) }}</strong>
    </p>
  </header>

  <section v-if="activeTrip" class="hs-now is-trip">
    <div class="hs-now-top">
      <PlaceArt :code="activeTrip.region" :size="28" />
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.explore.onTrip', { name: activeRegionName }) }}</b>
        <span v-if="tripTimer" class="hs-now-sub">
          {{ $t('games.homestead.explore.tripCost', { m: tripTimer.unit / 60000 }) }}
        </span>
      </div>
    </div>
    <WorkProgress v-if="tripTimer" :timer="tripTimer" :label="activeRegionName" />
  </section>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.regions') }}</span>
  </h2>
  <p v-if="wildIndex?.length" class="hs-inspector">{{ $t('games.homestead.wildLink.note') }}</p>
  <div class="hs-region-grid">
    <article v-for="row in regions" :key="row.code" class="hs-region" :class="{ 'is-blocked': !row.ok }">
      <header class="hs-region-head">
        <b class="explore-place-name"><PlaceArt :code="row.code" :size="28" />{{ row.name }}</b>
        <span>{{ $t('games.homestead.explore.minutes', { n: row.minutes }) }}</span>
      </header>
      <p class="hs-region-line">
        {{ $t('games.homestead.explore.requireLine', { skill: row.skillName, n: row.requireLevel }) }} ·
        {{ $t('games.homestead.explore.powerFloor', { n: row.powerFloor }) }} ·
        {{ $t('games.homestead.explore.expectScore', { n: row.expectScore }) }}
      </p>
      <p class="hs-region-line">{{ row.feeText }}</p>
      <label v-if="row.fieldSupplies?.length" class="hs-region-line">
        {{ $t('games.homestead.explore.fieldKit') }}
        <select :value="selectedKit(row)" :disabled="busy" @change="kits[row.code] = $event.target.value">
          <option value="">{{ $t('games.homestead.explore.noFieldKit') }}</option>
          <option v-for="kit in row.fieldSupplies" :key="kit.item" :value="kit.item">
            {{ $t('games.homestead.explore.fieldChoice', { name: kit.name, qty: kit.qty, event: kit.event, n: kit.score }) }}
          </option>
        </select>
      </label>
      <button v-if="scoutMap[row.code]" type="button" class="hs-mini" @click="$emit('wild', scoutMap[row.code].id)">
        {{
          $t('games.homestead.wildLink.scout', {
            region: pickName(scoutMap[row.code], locale),
            n: expedition?.scouts?.[scoutMap[row.code].id] || 0,
          })
        }}
        ↗
      </button>
      <p class="hs-region-line">{{ $t('games.homestead.explore.gearHint', { q: row.qualityName, list: row.gearNames }) }}</p>
      <div class="hs-region-events">
        <span v-for="ev in row.events" :key="ev.key" class="hs-ev"> {{ ev.label }} {{ ev.difficulty }} </span>
      </div>
      <div class="hs-region-foot">
        <span v-if="row.reason" class="hs-region-reason">{{ row.reason }}</span>
        <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="dispatch(row, selectedKit(row))">
          {{ $t('games.homestead.explore.dispatch') }}
        </button>
      </div>
    </article>
  </div>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.shop') }}</span>
  </h2>
  <article class="hs-shop-item">
    <div class="hs-craft-foot">
      <span>{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</span>
      <button type="button" class="hs-mini is-main" :disabled="busy" @click="$emit('gotoShop')">
        {{ $t('games.homestead.explore.toShop') }}
      </button>
    </div>
  </article>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.history') }}</span>
  </h2>
  <p v-if="!tripHistory.length" class="hs-empty">{{ $t('games.homestead.explore.historyEmpty') }}</p>
  <div v-else class="hs-history">
    <button v-for="row in tripHistory" :key="row.id" type="button" class="hs-history-row" @click="openReport(row.report)">
      <span class="hs-history-name">{{ row.name }}</span>
      <span class="hs-history-meta">
        {{ $t('games.homestead.explore.historyPassed', { p: row.passed, n: row.total }) }} · + {{ $t('games.homestead.points') }}
        {{ row.points }}
      </span>
    </button>
  </div>
</template>

<script setup>
import { computed, reactive } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead'
import PlaceArt from './PlaceArt.vue'
import WorkProgress from './WorkProgress.vue'

const kits = reactive({})
const selectedKit = (row) => (row.fieldSupplies?.some((kit) => kit.item === kits[row.code]) ? kits[row.code] : '')

// 探险页:区域、手记历史;兑换所挪到集市,这里只留入口。
defineEmits(['gotoShop', 'wild'])
const { locale } = useI18n()
const props = defineProps({
  initialRegion: String,
  wildIndex: Array,
  tripTimer: Object,
  activeRegionName: null,
  activeTrip: null,
  busy: null,
  compact: null,
  dispatch: null,
  expResetText: null,
  expedition: null,
  openReport: null,
  pane: null,
  points: null,
  power: null,
  regionRows: null,
  tripHistory: null,
})
const scoutMap = computed(() => Object.fromEntries((props.wildIndex || []).flatMap((route) => route.areas.map((code) => [code, route]))))
const regions = computed(() => {
  const rows = props.regionRows || []
  const selected = rows.find((row) => row.code === props.initialRegion)
  return selected ? [selected, ...rows.filter((row) => row !== selected)] : rows
})
</script>

<style scoped>
.explore-place-name {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
</style>
