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
    <p class="hs-now-sub">
      <strong v-if="expedition.combatLevel != null"
        >{{ $t('games.homestead.professions.combatLevel', { n: expedition.combatLevel }) }} ·
      </strong>
      {{ $t('games.homestead.explore.hint', { n: power }) }}
    </p>
  </header>

  <section v-if="activeTrip" class="hs-now is-trip">
    <div class="hs-now-top">
      <PlaceArt :code="activeTrip.region" :size="28" />
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.explore.onTrip', { name: activeRegionName }) }}</b>
        <span class="hs-now-sub">
          {{ $t('games.homestead.explore.tripLeft', { m: activeLeft.minutes, s: pad2(activeLeft.seconds) }) }}
        </span>
      </div>
    </div>
  </section>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.regions') }}</span>
    <em>{{ $t('games.homestead.explore.regionsHint') }}</em>
  </h2>
  <div class="hs-region-grid">
    <article v-for="row in regionRows" :key="row.code" class="hs-region" :class="{ 'is-blocked': !row.ok }">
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
      <p class="hs-region-line">{{ $t('games.homestead.explore.gearHint', { q: row.qualityName, list: row.gearNames }) }}</p>
      <div class="hs-region-events">
        <span v-for="ev in row.events" :key="ev.key" class="hs-ev"> {{ ev.label }} {{ ev.difficulty }} </span>
      </div>
      <div class="hs-region-foot">
        <span v-if="row.reason" class="hs-region-reason">{{ row.reason }}</span>
        <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="dispatch(row)">
          {{ $t('games.homestead.explore.dispatch') }}
        </button>
      </div>
    </article>
  </div>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.shop') }}</span>
    <em>{{ $t('games.homestead.explore.shopHint') }}</em>
  </h2>
  <article class="hs-shop-item">
    <p class="hs-craft-line">{{ $t('games.homestead.explore.shopMoved') }}</p>
    <div class="hs-craft-foot">
      <span>{{ $t('games.homestead.explore.pointsNow', { n: compact(points) }) }}</span>
      <button type="button" class="hs-mini is-main" :disabled="busy" @click="$emit('gotoShop')">
        {{ $t('games.homestead.explore.toShop') }}
      </button>
    </div>
  </article>

  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.explore.history') }}</span>
    <em>{{ $t('games.homestead.explore.historyHint') }}</em>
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
import PlaceArt from './PlaceArt.vue'

// 探险页:区域、手记历史;兑换所挪到集市,这里只留入口。
defineEmits(['gotoShop'])
defineProps({
  activeLeft: null,
  activeRegionName: null,
  activeTrip: null,
  busy: null,
  compact: null,
  dispatch: null,
  expResetText: null,
  expedition: null,
  openReport: null,
  pad2: null,
  pane: null,
  points: null,
  power: null,
  regionRows: null,
  tripHistory: null,
})
</script>

<style scoped>
.explore-place-name {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
</style>
