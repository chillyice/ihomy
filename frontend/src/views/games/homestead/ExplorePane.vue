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
    <p class="hs-now-sub">{{ $t('games.homestead.explore.hint', { n: power }) }}</p>
  </header>

  <section v-if="activeTrip" class="hs-now is-trip">
    <div class="hs-now-top">
      <span class="hs-now-icon" aria-hidden="true">⛺</span>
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
        <b>{{ row.name }}</b>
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
  <div class="hs-shop-grid">
    <article v-for="row in shopRows" :key="row.code" class="hs-shop-item">
      <header class="hs-shop-head">
        <b>{{ row.name }}</b>
        <em>{{ $t('games.homestead.explore.pointsCost', { n: row.points }) }}</em>
      </header>
      <p class="hs-craft-line">{{ row.info }}</p>
      <p v-if="row.desc" class="hs-craft-line">{{ row.desc }}</p>
      <div class="hs-craft-foot">
        <span>{{ row.ok ? '' : $t('games.homestead.explore.notEnough') }}</span>
        <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="openShopQty(row)">
          {{ $t('games.homestead.explore.exchange') }}
        </button>
      </div>
      <div v-if="shopPanel === row.code" class="hs-qty-panel">
        <QtyPicker
          :model-value="shopQty"
          @update:model-value="$emit('update:shopQty', $event)"
          :max="shopMax(row)"
          :unit-price="row.points"
          :unit="$t('games.homestead.points')"
        />
        <button type="button" class="hs-mini is-main" :disabled="busy" @click="confirmExchange(row)">
          {{ $t('games.homestead.explore.exchange') }}
        </button>
      </div>
    </article>
  </div>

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
// 探险页:区域、兑换所、手记历史;判定与产出全在服务端。
import QtyPicker from '@/components/games/QtyPicker.vue'

defineEmits(['update:shopQty'])
defineProps({
  activeLeft: null,
  activeRegionName: null,
  activeTrip: null,
  busy: null,
  compact: null,
  confirmExchange: null,
  dispatch: null,
  expResetText: null,
  expedition: null,
  openReport: null,
  openShopQty: null,
  pad2: null,
  pane: null,
  points: null,
  power: null,
  regionRows: null,
  shopMax: null,
  shopPanel: null,
  shopQty: null,
  shopRows: null,
  tripHistory: null,
})
</script>
